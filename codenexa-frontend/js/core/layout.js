import { logout } from "./authGuard.js";
import { renderBrand } from "./brand.js";
import { getUser } from "./session.js";

/* ---------- Theme (saved in this browser) ---------- */
const THEME_KEY = "codenexa.theme";

export function getTheme() {
  try {
    return localStorage.getItem(THEME_KEY) === "light" ? "light" : "dark";
  } catch {
    return "dark";
  }
}

export function applyTheme() {
  document.documentElement.dataset.theme = getTheme();
}

export function setTheme(theme) {
  try {
    localStorage.setItem(THEME_KEY, theme);
  } catch {
    // storage unavailable: the theme just won't be remembered
  }
  applyTheme();
}

applyTheme(); // runs as soon as any protected page loads this file

/* ---------- Icons (static markup, no user data) ---------- */
const svg = (inner) =>
  `<svg viewBox="0 0 24 24" width="20" height="20" fill="none" stroke="currentColor" stroke-width="2" ` +
  `stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">${inner}</svg>`;

const ICONS = {
  folder: '<path d="M22 19a2 2 0 0 1-2 2H4a2 2 0 0 1-2-2V5a2 2 0 0 1 2-2h5l2 3h9a2 2 0 0 1 2 2z"/>',
  code: '<polyline points="16 18 22 12 16 6"/><polyline points="8 6 2 12 8 18"/>',
  zap: '<polygon points="13 2 3 14 12 14 11 22 21 10 12 10 13 2"/>',
  trend: '<polyline points="23 6 13.5 15.5 8.5 10.5 1 18"/><polyline points="17 6 23 6 23 12"/>',
  user: '<path d="M20 21v-2a4 4 0 0 0-4-4H8a4 4 0 0 0-4 4v2"/><circle cx="12" cy="7" r="4"/>',
  settings:
    '<line x1="4" y1="21" x2="4" y2="14"/><line x1="4" y1="10" x2="4" y2="3"/><line x1="12" y1="21" x2="12" y2="12"/>' +
    '<line x1="12" y1="8" x2="12" y2="3"/><line x1="20" y1="21" x2="20" y2="16"/><line x1="20" y1="12" x2="20" y2="3"/>' +
    '<line x1="1" y1="14" x2="7" y2="14"/><line x1="9" y1="8" x2="15" y2="8"/><line x1="17" y1="16" x2="23" y2="16"/>',
  logout:
    '<path d="M9 21H5a2 2 0 0 1-2-2V5a2 2 0 0 1 2-2h4"/><polyline points="16 17 21 12 16 7"/>' +
    '<line x1="21" y1="12" x2="9" y2="12"/>',
  menu: '<line x1="3" y1="12" x2="21" y2="12"/><line x1="3" y1="6" x2="21" y2="6"/><line x1="3" y1="18" x2="21" y2="18"/>',
};

const NAV_ITEMS = [
  { key: "project-hub", label: "Project Hub", href: "project-hub.html", icon: ICONS.folder },
  { key: "code-intelligence", label: "Code Intelligence", href: "code-intelligence.html", icon: ICONS.code },
  { key: "enhancement-engine", label: "Enhancement Engine", href: "enhancement-engine.html", icon: ICONS.zap },
  { key: "progress-tracker", label: "Progress Tracker", href: "progress-tracker.html", icon: ICONS.trend },
];

/* ---------- Shell ---------- */
// Wraps the page's <main id="page-content"> with the sidebar and top bar.
// active: which sidebar item to highlight (or null). title: shown in the top bar.
export function renderShell({ active = null, title = "" } = {}) {
  const content = document.getElementById("page-content");

  const shell = document.createElement("div");
  shell.className = "app-shell";
  shell.innerHTML = `
    <aside class="sidebar" id="sidebar">
      <a class="sidebar-brand brand" href="project-hub.html" data-brand></a>
      <nav class="sidebar-nav" aria-label="Main navigation">
        ${NAV_ITEMS.map(
          (item) =>
            `<a class="nav-link${item.key === active ? " is-active" : ""}" href="${item.href}"` +
            `${item.key === active ? ' aria-current="page"' : ""}>${svg(item.icon)}<span>${item.label}</span></a>`
        ).join("")}
      </nav>
    </aside>
    <div class="sidebar-overlay" id="sidebar-overlay"></div>
    <div class="app-body">
      <header class="topbar">
        <div class="topbar-left">
          <button class="icon-btn menu-button" id="menu-button" type="button" aria-label="Open menu">${svg(ICONS.menu)}</button>
          <h1 class="topbar-title" id="topbar-title"></h1>
        </div>
        <div class="user-menu">
          <button class="user-menu-trigger" id="user-menu-trigger" type="button" aria-haspopup="true" aria-expanded="false">
            <span class="avatar" id="user-avatar"></span>
            <span class="user-menu-name" id="user-menu-name"></span>
          </button>
          <div class="dropdown" id="user-dropdown" hidden>
            <div class="dropdown-header">
              <strong id="dropdown-name"></strong>
              <span id="dropdown-email"></span>
            </div>
            <a class="dropdown-item" href="profile.html">${svg(ICONS.user)}Profile</a>
            <a class="dropdown-item" href="settings.html">${svg(ICONS.settings)}Settings</a>
            <button class="dropdown-item" id="logout-btn" type="button">${svg(ICONS.logout)}Logout</button>
          </div>
        </div>
      </header>
    </div>`;

  shell.querySelector(".app-body").append(content); // moves the page content into the shell
  document.body.prepend(shell);

  renderBrand();
  updateShellUser(getUser());
  document.getElementById("topbar-title").textContent = title;
  if (title) document.title = `${title} | CodeNexa`;

  // Mobile sidebar
  const sidebar = document.getElementById("sidebar");
  const overlay = document.getElementById("sidebar-overlay");
  const setSidebar = (open) => {
    sidebar.classList.toggle("is-open", open);
    overlay.classList.toggle("is-visible", open);
  };
  document.getElementById("menu-button").addEventListener("click", () => setSidebar(true));
  overlay.addEventListener("click", () => setSidebar(false));

  // User dropdown
  const trigger = document.getElementById("user-menu-trigger");
  const dropdown = document.getElementById("user-dropdown");
  const setDropdown = (open) => {
    dropdown.hidden = !open;
    trigger.setAttribute("aria-expanded", String(open));
  };
  trigger.addEventListener("click", (event) => {
    event.stopPropagation();
    setDropdown(dropdown.hidden);
  });
  document.addEventListener("click", (event) => {
    if (!dropdown.contains(event.target)) setDropdown(false);
  });
  document.addEventListener("keydown", (event) => {
    if (event.key === "Escape") {
      setDropdown(false);
      setSidebar(false);
    }
  });

  document.getElementById("logout-btn").addEventListener("click", logout);
}

// Refreshes the name and email shown in the shell (e.g. after editing the profile).
export function updateShellUser(user) {
  if (!user) return;
  const set = (id, text) => {
    const element = document.getElementById(id);
    if (element) element.textContent = text;
  };
  set("user-avatar", initials(user.name));
  set("user-menu-name", user.name);
  set("dropdown-name", user.name);
  set("dropdown-email", user.email);
}

function initials(name) {
  const parts = String(name || "").trim().split(/\s+/).filter(Boolean);
  const first = parts[0]?.[0] ?? "?";
  const last = parts.length > 1 ? parts[parts.length - 1][0] : "";
  return (first + last).toUpperCase();
}