// MyCityGov: 3D μακέτα της πόλης (Three.js).
// Το Δημαρχείο στο κέντρο, ένα κτίριο για κάθε τμήμα του Δήμου γύρω του.
// Τα τμήματα διαβάζονται από τον κατάλογο υπηρεσιών της σελίδας (data-department-id / data-department-name),
// οπότε δεν χρειάζεται κάτι επιπλέον από τον server.
//
// <div class="city" data-city="interactive">  -> hover/κλικ σε κτίριο φιλτράρει τον κατάλογο
// <div class="city" data-city="ambient">      -> μόνο διακοσμητική (σελίδες σύνδεσης/εγγραφής)

import * as THREE from 'three';

const COLORS = {
    plate: 0xE2E9E7,
    plateSide: 0xCBD6D3,
    street: 0xF6F8F7,
    building: 0xFFFFFF,
    edge: 0xAFBFBB,
    petrol: 0x0F5257,
    petrolLight: 0x3F7F83,
    tree: 0x95B8A4,
    trunk: 0x8C7B6B,
};

const reducedMotion = window.matchMedia('(prefers-reduced-motion: reduce)').matches;

document.querySelectorAll('[data-city]').forEach((root) => {
    try {
        createCity(root);
    } catch (e) {
        // Χωρίς WebGL η σελίδα λειτουργεί κανονικά· απλώς δεν εμφανίζεται η μακέτα
        root.classList.add('city--unavailable');
        console.warn('Η 3D μακέτα δεν φορτώθηκε:', e);
    }
});

function readDepartments() {
    const map = new Map();
    document.querySelectorAll('[data-department-id]').forEach((el) => {
        const id = el.dataset.departmentId;
        if (!id) return;
        if (!map.has(id)) map.set(id, { id, name: el.dataset.departmentName || '', services: 0 });
        map.get(id).services += 1;
    });
    return [...map.values()];
}

function createCity(root) {
    const interactive = root.dataset.city === 'interactive';
    const stage = root.querySelector('.city__stage');
    const label = root.querySelector('.city__label');

    let departments = interactive ? readDepartments() : [];
    if (departments.length === 0) {
        // Διακοσμητική εκδοχή: κτίρια χωρίς όνομα
        departments = [2, 1, 3, 1, 2, 4, 1, 2].map((s, i) => ({ id: 'd' + i, name: '', services: s }));
    }

    const renderer = new THREE.WebGLRenderer({ antialias: true, alpha: true });
    renderer.setPixelRatio(Math.min(window.devicePixelRatio, 2));
    renderer.shadowMap.enabled = true;
    renderer.shadowMap.type = THREE.PCFShadowMap;
    renderer.outputColorSpace = THREE.SRGBColorSpace;
    stage.appendChild(renderer.domElement);

    const scene = new THREE.Scene();

    // Ορθογραφική κάμερα: μοιάζει με αρχιτεκτονική μακέτα, όχι με παιχνίδι
    const camera = new THREE.OrthographicCamera(-1, 1, 1, -1, 0.1, 100);
    camera.position.set(14, 12, 14);
    camera.lookAt(0, 0.6, 0);

    scene.add(new THREE.HemisphereLight(0xffffff, 0xC4D2CF, 1.7));
    const sun = new THREE.DirectionalLight(0xffffff, 2.1);
    sun.position.set(-7, 14, 5);
    sun.castShadow = true;
    sun.shadow.mapSize.set(2048, 2048);
    sun.shadow.camera.left = -10;
    sun.shadow.camera.right = 10;
    sun.shadow.camera.top = 10;
    sun.shadow.camera.bottom = -10;
    sun.shadow.radius = 4;
    sun.shadow.bias = -0.0005;
    scene.add(sun);

    const city = new THREE.Group();
    scene.add(city);

    const mat = (color, extra = {}) => new THREE.MeshStandardMaterial({ color, roughness: 0.92, metalness: 0, ...extra });
    const edgeMat = new THREE.LineBasicMaterial({ color: COLORS.edge });

    function box(w, h, d, color, x = 0, y = 0, z = 0, edges = true) {
        const geo = new THREE.BoxGeometry(w, h, d);
        const mesh = new THREE.Mesh(geo, mat(color));
        mesh.position.set(x, y, z);
        mesh.castShadow = true;
        mesh.receiveShadow = true;
        if (edges) mesh.add(new THREE.LineSegments(new THREE.EdgesGeometry(geo), edgeMat));
        return mesh;
    }

    // ---- Βάση της μακέτας και δρόμοι
    const SIZE = 15;
    const plate = box(SIZE, 0.5, SIZE, COLORS.plate, 0, -0.25, 0);
    plate.castShadow = false;
    city.add(plate);
    const streetW = 1.3;
    city.add(flat(SIZE, streetW, 0, 0));
    city.add(flat(streetW, SIZE, 0, 0));
    const plaza = new THREE.Mesh(new THREE.CylinderGeometry(2.7, 2.7, 0.03, 48), mat(COLORS.street));
    plaza.position.y = 0.02;
    plaza.receiveShadow = true;
    city.add(plaza);

    function flat(w, d, x, z) {
        const m = new THREE.Mesh(new THREE.BoxGeometry(w, 0.02, d), mat(COLORS.street));
        m.position.set(x, 0.01, z);
        m.receiveShadow = true;
        return m;
    }

    // ---- Δημαρχείο: νεοκλασικό, με κολόνες και αέτωμα
    const hall = new THREE.Group();
    hall.add(box(3.4, 0.18, 2.6, COLORS.building, 0, 0.09, 0));
    hall.add(box(3.1, 0.18, 2.3, COLORS.building, 0, 0.27, 0));
    hall.add(box(2.7, 1.3, 1.5, COLORS.building, 0, 1.01, -0.3));
    for (let i = 0; i < 6; i++) {
        const col = new THREE.Mesh(new THREE.CylinderGeometry(0.09, 0.1, 1.3, 12), mat(COLORS.building));
        col.position.set(-1.15 + i * 0.46, 1.01, 0.75);
        col.castShadow = true;
        hall.add(col);
    }
    hall.add(box(2.9, 0.16, 2.1, COLORS.building, 0, 1.74, 0));
    const tri = new THREE.Shape();
    tri.moveTo(-1.45, 0);
    tri.lineTo(1.45, 0);
    tri.lineTo(0, 0.55);
    tri.closePath();
    const pedGeo = new THREE.ExtrudeGeometry(tri, { depth: 2.1, bevelEnabled: false });
    const pediment = new THREE.Mesh(pedGeo, mat(COLORS.building));
    pediment.position.set(0, 1.82, -1.05);
    pediment.castShadow = true;
    pediment.add(new THREE.LineSegments(new THREE.EdgesGeometry(pedGeo), edgeMat));
    hall.add(pediment);
    const pole = new THREE.Mesh(new THREE.CylinderGeometry(0.025, 0.025, 1.1, 8), mat(0x9AA8A6));
    pole.position.set(0, 2.9, -0.2);
    hall.add(pole);
    const flag = new THREE.Mesh(new THREE.BoxGeometry(0.5, 0.3, 0.02), mat(COLORS.petrol));
    flag.position.set(0.26, 3.28, -0.2);
    hall.add(flag);
    city.add(hall);

    // ---- Οικόπεδα: 4 τεταρτημόρια, κοντά στο κέντρο πρώτα
    const plots = [];
    for (const r of [[3.6, 3.6], [5.6, 3.6], [3.6, 5.6], [5.6, 5.6]]) {
        for (const [sx, sz] of [[1, 1], [-1, 1], [-1, -1], [1, -1]]) plots.push([r[0] * sx, r[1] * sz]);
    }

    const buildings = [];
    departments.slice(0, plots.length).forEach((dep, i) => {
        const [x, z] = plots[i];
        const h = Math.min(0.9 + dep.services * 0.55, 4.2);
        const g = new THREE.Group();
        g.position.set(x, 0, z);
        const body = box(1.5, h, 1.5, COLORS.building, 0, h / 2, 0);
        const roof = box(1.66, 0.12, 1.66, COLORS.building, 0, h + 0.06, 0);
        // «Παράθυρα»: λεπτές ρίγες σε κάθε όροφο
        for (let y = 0.55; y < h - 0.2; y += 0.55) {
            body.add(box(1.52, 0.05, 1.52, 0xE9EEEC, 0, y - h / 2, 0, false));
        }
        g.add(body, roof);
        g.userData = { dep, body, roof, height: h };
        g.scale.y = reducedMotion ? 1 : 0.001;
        city.add(g);
        buildings.push(g);
    });

    // ---- Δέντρα στα άδεια οικόπεδα και κατά μήκος των δρόμων
    const treeSpots = plots.slice(buildings.length).flatMap(([x, z]) => [[x - 0.4, z - 0.4], [x + 0.45, z + 0.3]]);
    for (let t = -6.6; t <= 6.6; t += 1.65) {
        if (Math.abs(t) < 3) continue;
        treeSpots.push([t, 1.05], [-1.05, t]);
    }
    treeSpots.forEach(([x, z], i) => {
        const tree = new THREE.Group();
        const trunk = new THREE.Mesh(new THREE.CylinderGeometry(0.04, 0.05, 0.3, 6), mat(COLORS.trunk));
        trunk.position.y = 0.15;
        const crown = new THREE.Mesh(new THREE.IcosahedronGeometry(0.28 + (i % 3) * 0.05, 0), mat(COLORS.tree, { flatShading: true }));
        crown.position.y = 0.5;
        crown.castShadow = true;
        trunk.castShadow = true;
        tree.add(trunk, crown);
        tree.position.set(x, 0, z);
        city.add(tree);
    });

    // ---- Μέγεθος
    function resize() {
        const w = stage.clientWidth;
        const h = stage.clientHeight;
        if (!w || !h) return;
        renderer.setSize(w, h, false);
        const aspect = w / h;
        const view = 8.1;
        camera.left = -view * aspect;
        camera.right = view * aspect;
        camera.top = view;
        camera.bottom = -view;
        camera.zoom = aspect < 1 ? 0.85 : 1;
        camera.updateProjectionMatrix();
        requestRender();
    }
    new ResizeObserver(resize).observe(stage);

    // ---- Αλληλεπίδραση
    const raycaster = new THREE.Raycaster();
    const pointer = new THREE.Vector2(9, 9);
    let hovered = null;
    let selectedId = null;
    let parallax = 0;

    function paint() {
        buildings.forEach((b) => {
            const { dep, body, roof } = b.userData;
            const active = dep.id === selectedId;
            const hot = b === hovered;
            const color = active ? COLORS.petrol : hot ? COLORS.petrolLight : COLORS.building;
            body.material.color.setHex(color);
            roof.material.color.setHex(color);
        });
        requestRender();
    }

    function showLabel(b) {
        if (!label) return;
        if (!b || !b.userData.dep.name) {
            label.hidden = true;
            return;
        }
        const { dep, height } = b.userData;
        const p = new THREE.Vector3(0, height + 0.4, 0);
        b.localToWorld(p);
        p.project(camera);
        const rect = stage.getBoundingClientRect();
        label.style.left = ((p.x + 1) / 2) * rect.width + 'px';
        label.style.top = ((1 - p.y) / 2) * rect.height + 'px';
        label.textContent = dep.name + (dep.services === 1 ? ', 1 υπηρεσία' : ', ' + dep.services + ' υπηρεσίες');
        label.hidden = false;
    }

    function pick(event) {
        const rect = renderer.domElement.getBoundingClientRect();
        pointer.x = ((event.clientX - rect.left) / rect.width) * 2 - 1;
        pointer.y = -((event.clientY - rect.top) / rect.height) * 2 + 1;
        raycaster.setFromCamera(pointer, camera);
        const hit = raycaster.intersectObjects(buildings, true)[0];
        if (!hit) return null;
        let o = hit.object;
        while (o && !buildings.includes(o)) o = o.parent;
        return o;
    }

    if (interactive) {
        renderer.domElement.addEventListener('pointermove', (e) => {
            parallax = (e.clientX / window.innerWidth - 0.5) * 0.25;
            const b = pick(e);
            if (b !== hovered) {
                hovered = b;
                renderer.domElement.style.cursor = b ? 'pointer' : '';
                paint();
            }
            showLabel(hovered);
        });
        renderer.domElement.addEventListener('pointerleave', () => {
            hovered = null;
            parallax = 0;
            renderer.domElement.style.cursor = '';
            showLabel(null);
            paint();
        });
        renderer.domElement.addEventListener('click', (e) => {
            const b = pick(e);
            if (b) select(b.userData.dep.id === selectedId ? null : b.userData.dep.id, true);
        });
        buildChips();
    }

    // Επιλογή τμήματος: κοινή για κλικ σε κτίριο και για τα κουμπιά (προσβάσιμος δρόμος)
    function select(id, fromScene) {
        selectedId = id;
        paint();
        root.dispatchEvent(new CustomEvent('city:select', { bubbles: true, detail: { departmentId: id } }));
        document.querySelectorAll('.chips [data-chip]').forEach((c) => {
            c.setAttribute('aria-pressed', String(c.dataset.chip === (id ?? '')));
        });
        document.querySelectorAll('.catalog [data-department-id]').forEach((li) => {
            li.hidden = id !== null && li.dataset.departmentId !== id;
        });
        const status = document.getElementById('catalog-status');
        if (status) {
            const dep = departments.find((d) => d.id === id);
            status.textContent = dep ? 'Υπηρεσίες του τμήματος ' + dep.name : 'Όλες οι υπηρεσίες';
        }
        if (fromScene) {
            document.getElementById('services')?.scrollIntoView({ behavior: reducedMotion ? 'auto' : 'smooth' });
        }
    }

    function buildChips() {
        const host = document.querySelector('.chips');
        if (!host || departments.length < 2) return;
        const make = (id, text) => {
            const b = document.createElement('button');
            b.type = 'button';
            b.className = 'chip';
            b.dataset.chip = id;
            b.textContent = text;
            b.setAttribute('aria-pressed', String(id === ''));
            b.addEventListener('click', () => select(id === '' ? null : id, false));
            host.appendChild(b);
        };
        make('', 'Όλα τα τμήματα');
        departments.forEach((d) => make(d.id, d.name));
        host.hidden = false;
    }

    // ---- Κίνηση: η πόλη «χτίζεται» μία φορά στη φόρτωση, μετά ήρεμη ταλάντωση
    let start = null;
    let visible = true;
    let needsRender = true;
    function requestRender() {
        needsRender = true;
    }

    new IntersectionObserver(([entry]) => {
        visible = entry.isIntersecting;
    }).observe(root);

    const baseRotation = 0;
    let currentParallax = 0;

    function frame(now) {
        requestAnimationFrame(frame);
        if (!visible || document.hidden) return;
        if (start === null) start = now;
        const t = (now - start) / 1000;

        if (!reducedMotion) {
            buildings.forEach((b, i) => {
                const local = Math.min(Math.max((t - 0.15 - i * 0.09) / 0.7, 0), 1);
                const eased = local === 1 ? 1 : 1 - Math.pow(1 - local, 3) * Math.cos(local * Math.PI * 0.5);
                b.scale.y = Math.max(eased, 0.001);
            });
            currentParallax += (parallax - currentParallax) * 0.06;
            city.rotation.y = baseRotation + Math.sin(t * 0.12) * 0.18 + currentParallax;
            needsRender = true;
        }
        if (needsRender) {
            renderer.render(scene, camera);
            needsRender = false;
            if (!root.classList.contains('is-ready')) root.classList.add('is-ready');
        }
    }

    resize();
    requestAnimationFrame(frame);
}
