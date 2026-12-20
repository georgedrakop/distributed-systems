const connection = document.getElementById("connection");
const events = new EventSource("/admin/events");

events.addEventListener("dashboard", (event) => {
    const snapshot = new DOMParser().parseFromString(event.data, "text/html");
    const board = snapshot.getElementById("live");
    if (board) {
        document.getElementById("live").replaceWith(board);
        connection.textContent = "Ζωντανά · " + new Date().toLocaleTimeString("el-GR");
    }
});

events.onerror = () => {
    connection.textContent = "Επανασύνδεση…";
};
