/*
 * Live πίνακας admin (templates/admin/dashboard.html).
 *
 * 1. Ανοίγει WebSocket στο /admin/live. Ο server στέλνει JSON:
 *      {"type":"stats",   "data":{applicationsByStatus, byDepartment[], averageDecisionHours, overdueTotal, reportsByStatus}}
 *      {"type":"traffic", "data":{visitors, views, lastViewAt, top[{visitor,total}], workers{worker:views}}}
 *      {"type":"workerStats", "data":{worker, computedAt, applicationsByStatus, overdueTotal, byDepartment[], ...}}
 *    και γεμίζει τα ΙΔΙΑ κελιά που έφτιαξε το Thymeleaf (data-live, data-dep, data-field, data-bar).
 * 2. Αν κοπεί, ξαναπροσπαθεί σε 2, 4, 8... έως 30 s (το WebSocket δεν ξανασυνδέεται μόνο του).
 * 3. Αν αποτύχει 3 φορές στη σειρά, περνά σε απλό HTTP: GET /admin/live.json κάθε 10 s,
 *    και συνεχίζει να δοκιμάζει το WebSocket κάθε 30 s. Μόλις ανοίξει, σταματά το polling.
 * Χωρίς JavaScript η σελίδα δείχνει ό,τι ήταν στη βάση τη στιγμή που άνοιξε.
 */
(function () {
    "use strict";

    const WS_PATH = "/admin/live";
    const JSON_PATH = "/admin/live.json";
    const FAILURES_BEFORE_POLLING = 3;
    const POLL_EVERY_MS = 10000;
    const MAX_RETRY_MS = 30000;
    const ZONE = "Europe/Athens";

    const statusBox = document.getElementById("live-status");
    if (!statusBox) {
        return; // δεν είμαστε στη σελίδα διαχείρισης
    }
    const statusText = statusBox.querySelector(".live-status__text");

    let socket = null;
    let retryDelay = 2000;
    let failures = 0;
    let pollTimer = null;
    let stopped = false;
    let dbStats = null;        // τα τελευταία στατιστικά της βάσης
    let workerStats = null;    // τα τελευταία στατιστικά του stats-worker

    // ------------------------------------------------------------------ κατάσταση σύνδεσης

    const STATES = {
        connecting: "Σύνδεση…",
        live: "Live",
        polling: "Live (ανανέωση κάθε 10 δευτ.)",
        offline: "Εκτός σύνδεσης, νέα προσπάθεια…",
        expired: "Η συνεδρία έληξε. Ανανεώστε τη σελίδα."
    };

    function showStatus(state) {
        statusBox.dataset.state = state;
        statusText.textContent = STATES[state];
    }

    // ------------------------------------------------------------------ βοηθητικά για τα κελιά

    function setCell(el, value) {
        if (!el) {
            return;
        }
        const text = String(value);
        if (el.textContent.trim() === text) {
            return;
        }
        el.textContent = text;
        // Το «άναμμα»: ξαναξεκινά την animation ακόμα κι αν το κελί άλλαξε πριν από λίγο.
        el.classList.remove("is-updated");
        void el.offsetWidth;
        el.classList.add("is-updated");
    }

    function live(name) {
        return document.querySelector('[data-live="' + name + '"]');
    }

    function hours(value) {
        if (value === null || value === undefined) {
            return "-";
        }
        return value.toLocaleString("el-GR", { minimumFractionDigits: 1, maximumFractionDigits: 1 }) + " ώρες";
    }

    function clock(iso) {
        if (!iso) {
            return "-";
        }
        return new Date(iso).toLocaleTimeString("el-GR", { timeZone: ZONE, hour12: false });
    }

    function percent(part, max) {
        return (part * 100 / max) + "%";
    }

    // ------------------------------------------------------------------ στατιστικά (από τη βάση)

    function renderStats(s) {
        dbStats = s;
        compareWithWorker();
        Object.entries(s.applicationsByStatus || {}).forEach(([status, n]) => setCell(live("apps." + status), n));
        Object.entries(s.reportsByStatus || {}).forEach(([status, n]) => setCell(live("reports." + status), n));
        setCell(live("overdueTotal"), s.overdueTotal);
        setCell(live("averageDecisionHours"), hours(s.averageDecisionHours));

        const departments = s.byDepartment || [];
        const max = Math.max(1, ...departments.map(d => d.pending + d.approved + d.rejected));
        departments.forEach(d => {
            const row = document.querySelector('tr[data-dep="' + d.departmentId + '"]');
            if (!row) {
                return; // νέο τμήμα: εμφανίζεται στο επόμενο άνοιγμα της σελίδας
            }
            ["pending", "approved", "rejected", "overdue"].forEach(f => setCell(row.querySelector('[data-field="' + f + '"]'), d[f]));
            const overdue = row.querySelector('[data-field="overdue"]');
            if (overdue) {
                overdue.classList.toggle("figures__alert", d.overdue > 0);
            }
            ["pending", "approved", "rejected"].forEach(f => {
                const bar = row.querySelector('[data-bar="' + f + '"]');
                if (bar) {
                    bar.style.width = percent(d[f], max);
                }
            });
        });
    }

    // ------------------------------------------------------------------ κίνηση (από τον Kafka)

    function renderTraffic(t) {
        setCell(live("traffic.visitors"), t.visitors);
        setCell(live("traffic.views"), t.views);
        setCell(live("traffic.lastViewAt"), clock(t.lastViewAt));
        renderTop(live("traffic.top"), t.top || []);
        renderWorkers(live("traffic.workers"), t.workers || {});
    }

    function renderTop(tbody, top) {
        if (!tbody) {
            return;
        }
        const before = new Map();
        tbody.querySelectorAll("tr[data-visitor]").forEach(tr => before.set(tr.dataset.visitor, tr.dataset.total));

        const max = top.length ? Math.max(1, top[0].total) : 1;
        const rows = top.map(v => {
            const tr = document.createElement("tr");
            tr.dataset.visitor = v.visitor;
            tr.dataset.total = String(v.total);

            const name = document.createElement("th");
            name.scope = "row";
            name.textContent = v.visitor;          // textContent: ποτέ HTML από δεδομένα

            const count = document.createElement("td");
            count.className = "count";
            count.textContent = String(v.total);
            if (before.has(v.visitor) && before.get(v.visitor) !== String(v.total) || !before.has(v.visitor) && before.size) {
                count.classList.add("is-updated");
            }

            const barCell = document.createElement("td");
            barCell.className = "col-bar";
            const bar = document.createElement("div");
            bar.className = "bar";
            bar.setAttribute("aria-hidden", "true");
            const seg = document.createElement("span");
            seg.className = "bar__seg bar__seg--traffic";
            seg.style.width = percent(v.total, max);
            bar.appendChild(seg);
            barCell.appendChild(bar);

            tr.append(name, count, barCell);
            return tr;
        });

        if (!rows.length) {
            const tr = document.createElement("tr");
            tr.className = "traffic-empty";
            const td = document.createElement("td");
            td.colSpan = 3;
            td.textContent = "Δεν έχουν καταγραφεί ακόμα προβολές.";
            tr.appendChild(td);
            rows.push(tr);
        }
        tbody.replaceChildren(...rows);
    }

    function renderWorkers(list, workers) {
        if (!list) {
            return;
        }
        const entries = Object.entries(workers);
        const items = entries.map(([worker, views]) => {
            const li = document.createElement("li");
            const name = document.createElement("span");
            name.className = "worker-list__name";
            name.textContent = worker;
            const count = document.createElement("span");
            count.className = "worker-list__count";
            count.textContent = String(views);
            li.append(name, count);
            return li;
        });
        if (!items.length) {
            const li = document.createElement("li");
            li.className = "traffic-empty";
            li.textContent = "Κανένας worker ακόμα.";
            items.push(li);
        }
        // Το άναμμα μόνο στα νούμερα που άλλαξαν.
        const old = new Map([...list.querySelectorAll("li")].map(li => [
            li.querySelector(".worker-list__name")?.textContent, li.querySelector(".worker-list__count")?.textContent]));
        items.forEach(li => {
            const name = li.querySelector(".worker-list__name")?.textContent;
            const count = li.querySelector(".worker-list__count");
            if (count && old.get(name) !== count.textContent) {
                count.classList.add("is-updated");
            }
        });
        list.replaceChildren(...items);
    }

    // ------------------------------------------------------------------ stats-worker (govapp.stats)

    function renderWorker(w) {
        workerStats = w;
        const apps = w.applicationsByStatus || {};
        ["PENDING", "APPROVED", "REJECTED"].forEach(status => setCell(live("worker.apps." + status), apps[status] || 0));
        setCell(live("worker.overdueTotal"), w.overdueTotal);
        setCell(live("worker.averageDecisionHours"), hours(w.averageDecisionHours));
        setCell(live("worker.name"), w.worker || "-");
        setCell(live("worker.processedEvents"), w.processedEvents);
        setCell(live("worker.duplicatesIgnored"), w.duplicatesIgnored);
        setCell(live("worker.lastEventType"), w.lastEventType || "-");
        setCell(live("worker.lastCorrelationId"), w.lastCorrelationId || "-");
        renderWorkerDepartments(live("worker.departments"), w.byDepartment || []);
        compareWithWorker();
        updateAgo();
    }

    function renderWorkerDepartments(tbody, departments) {
        if (!tbody) {
            return;
        }
        const before = new Map();
        tbody.querySelectorAll("tr[data-worker-dep]").forEach(tr => before.set(tr.dataset.workerDep, tr.dataset.values));

        const rows = departments.map(d => {
            const tr = document.createElement("tr");
            const values = [d.pending, d.approved, d.rejected, d.overdue].map(String);
            tr.dataset.workerDep = String(d.departmentId);
            tr.dataset.values = values.join(",");

            const name = document.createElement("th");
            name.scope = "row";
            name.textContent = d.departmentName || "Χωρίς τμήμα";
            tr.appendChild(name);

            const old = (before.get(String(d.departmentId)) || "").split(",");
            values.forEach((v, i) => {
                const td = document.createElement("td");
                td.className = "count";
                td.textContent = v;
                if (before.size && old[i] !== v) {
                    td.classList.add("is-updated");
                }
                if (i === 3 && d.overdue > 0) {
                    td.classList.add("figures__alert");
                }
                tr.appendChild(td);
            });
            return tr;
        });
        if (!rows.length) {
            const tr = document.createElement("tr");
            tr.className = "traffic-empty";
            const td = document.createElement("td");
            td.colSpan = 5;
            td.textContent = "Ο worker δεν έχει δει ακόμα αιτήματα. Πατήστε «Συγχρονισμός worker».";
            tr.appendChild(td);
            rows.push(tr);
        }
        tbody.replaceChildren(...rows);
    }

    /** Συμφωνούν ο worker και η βάση; Σε λίγα δευτερόλεπτα μετά από κάθε αλλαγή πρέπει να συμφωνούν ξανά. */
    function compareWithWorker() {
        const box = live("worker.sync");
        const badge = live("worker.agree");
        if (!box || !badge || !workerStats || !dbStats) {
            return;
        }
        const same = (a, b) => Object.keys({ ...(a || {}), ...(b || {}) })
            .every(k => Number((a || {})[k] || 0) === Number((b || {})[k] || 0));
        const agree = same(dbStats.applicationsByStatus, workerStats.applicationsByStatus)
            && same(dbStats.reportsByStatus, workerStats.reportsByStatus)
            && Number(dbStats.overdueTotal || 0) === Number(workerStats.overdueTotal || 0);
        box.dataset.state = agree ? "agree" : "behind";
        badge.textContent = agree ? "Συμφωνεί με τη βάση" : "Διαφέρει από τη βάση (σε αναμονή γεγονότων)";
    }

    function updateAgo() {
        const el = live("worker.ago");
        if (!el || !workerStats || !workerStats.computedAt) {
            return;
        }
        const seconds = Math.max(0, Math.round((Date.now() - new Date(workerStats.computedAt).getTime()) / 1000));
        el.textContent = seconds < 60
            ? "ενημερώθηκε πριν από " + seconds + " δευτ."
            : "ενημερώθηκε πριν από " + Math.floor(seconds / 60) + " λεπτ.";
    }

    function handle(type, data) {
        if (!data) {
            return;
        }
        if (type === "stats") {
            renderStats(data);
        } else if (type === "traffic") {
            renderTraffic(data);
        } else if (type === "workerStats") {
            renderWorker(data);
        }
    }

    // ------------------------------------------------------------------ WebSocket

    function connect() {
        if (stopped) {
            return;
        }
        if (!pollTimer) {
            showStatus("connecting");
        }
        const scheme = location.protocol === "https:" ? "wss" : "ws";
        socket = new WebSocket(scheme + "://" + location.host + WS_PATH);

        socket.onopen = () => {
            failures = 0;
            retryDelay = 2000;
            stopPolling();
            showStatus("live");
        };

        socket.onmessage = event => {
            try {
                const message = JSON.parse(event.data);
                handle(message.type, message.data);
            } catch (e) {
                console.warn("Live: άκυρο μήνυμα", e);
            }
        };

        socket.onclose = () => {
            socket = null;
            if (stopped) {
                return;
            }
            failures++;
            if (failures >= FAILURES_BEFORE_POLLING) {
                startPolling();                       // το WebSocket δεν δουλεύει: HTTP
                setTimeout(connect, MAX_RETRY_MS);    // και ξαναδοκιμάζουμε στο παρασκήνιο
            } else {
                showStatus("offline");
                setTimeout(connect, retryDelay);
                retryDelay = Math.min(retryDelay * 2, MAX_RETRY_MS);
            }
        };
        // Το onerror ακολουθείται πάντα από onclose, εκεί γίνεται ο χειρισμός.
    }

    // ------------------------------------------------------------------ fallback: HTTP polling

    async function poll() {
        try {
            const response = await fetch(JSON_PATH, {
                credentials: "same-origin",
                headers: { "Accept": "application/json" },
                cache: "no-store"
            });
            const isJson = (response.headers.get("Content-Type") || "").includes("application/json");
            if (response.status === 401 || response.status === 403 || response.redirected || !isJson) {
                expire();                              // η συνεδρία έληξε (redirect στο /login)
                return;
            }
            if (!response.ok) {
                showStatus("offline");
                return;
            }
            const snapshot = await response.json();
            handle("stats", snapshot.stats);
            handle("traffic", snapshot.traffic);
            handle("workerStats", snapshot.workerStats);
            showStatus("polling");
        } catch (e) {
            showStatus("offline");                     // ούτε HTTP: ο server δεν απαντά
        }
    }

    function startPolling() {
        if (pollTimer || stopped) {
            return;
        }
        poll();
        pollTimer = setInterval(poll, POLL_EVERY_MS);
    }

    function stopPolling() {
        if (pollTimer) {
            clearInterval(pollTimer);
            pollTimer = null;
        }
    }

    function expire() {
        stopped = true;
        stopPolling();
        if (socket) {
            socket.close();
        }
        showStatus("expired");
    }

    // Ο admin μπορεί να ζητήσει αμέσως φρέσκια εικόνα (π.χ. από το console): liveRefresh()
    window.liveRefresh = () => {
        if (socket && socket.readyState === WebSocket.OPEN) {
            socket.send(JSON.stringify({ type: "refresh" }));
        } else {
            poll();
        }
    };

    setInterval(updateAgo, 1000);
    connect();
})();
