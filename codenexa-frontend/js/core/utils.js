const EYE_ICONS = `
  <svg class="icon-eye" viewBox="0 0 24 24" width="20" height="20" fill="none" stroke="currentColor"
       stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">
    <path d="M1 12s4-8 11-8 11 8 11 8-4 8-11 8-11-8-11-8z"/><circle cx="12" cy="12" r="3"/>
  </svg>
  <svg class="icon-eye-off" viewBox="0 0 24 24" width="20" height="20" fill="none" stroke="currentColor"
       stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">
    <path d="M17.94 17.94A10.07 10.07 0 0 1 12 20c-7 0-11-8-11-8a18.45 18.45 0 0 1 5.06-5.94M9.9 4.24A9.12 9.12 0 0 1 12 4c7 0 11 8 11 8a18.5 18.5 0 0 1-2.16 3.19m-6.72-1.07a3 3 0 1 1-4.24-4.24"/>
    <line x1="1" y1="1" x2="23" y2="23"/>
  </svg>`;

export const isValidEmail = (value) => /^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(value);

// 8-72 characters, at least one letter and one number (same rule as the backend).
export const isValidPassword = (value) => /^(?=.*[A-Za-z])(?=.*\d).{8,72}$/.test(value);

// Adds a show/hide eye button inside every <div class="password-field">.
export function setupPasswordToggles() {
  document.querySelectorAll(".password-field").forEach((field) => {
    const input = field.querySelector("input");
    const button = document.createElement("button");
    button.type = "button";
    button.className = "password-toggle";
    button.setAttribute("aria-label", "Show password");
    button.setAttribute("aria-pressed", "false");
    button.innerHTML = EYE_ICONS;

    button.addEventListener("click", () => {
      const show = input.type === "password";
      input.type = show ? "text" : "password";
      button.setAttribute("aria-pressed", String(show));
      button.setAttribute("aria-label", show ? "Hide password" : "Show password");
    });
    field.appendChild(button);
  });
}

// type: "error" | "success" | "info". textContent keeps user-supplied text safe.
export function showBanner(form, message, type = "error") {
  const banner = form.querySelector("[data-banner]");
  banner.textContent = message;
  banner.className = `alert alert-${type}`;
  banner.hidden = false;
}

export function showFieldErrors(form, errors) {
  Object.entries(errors).forEach(([field, message]) => {
    const slot = form.querySelector(`[data-error-for="${field}"]`);
    const input = form.querySelector(`[name="${field}"]`);
    if (slot) slot.textContent = message;
    if (input) input.setAttribute("aria-invalid", "true");
  });
}

export function clearErrors(form) {
  const banner = form.querySelector("[data-banner]");
  banner.hidden = true;
  banner.textContent = "";
  form.querySelectorAll("[data-error-for]").forEach((slot) => (slot.textContent = ""));
  form.querySelectorAll("[aria-invalid]").forEach((input) => input.removeAttribute("aria-invalid"));
}

export function setLoading(button, isLoading, loadingText) {
  if (isLoading) {
    button.dataset.label = button.textContent;
    button.textContent = loadingText;
  } else {
    button.textContent = button.dataset.label;
  }
  button.disabled = isLoading;
}


// Small pop-up message in the corner. type: "success" | "error"
export function showToast(message, type = "success") {
  let container = document.querySelector(".toast-container");
  if (!container) {
    container = document.createElement("div");
    container.className = "toast-container";
    container.setAttribute("role", "status");
    document.body.append(container);
  }
  const toast = document.createElement("div");
  toast.className = `toast toast-${type}`;
  toast.textContent = message;
  container.append(toast);
  setTimeout(() => toast.remove(), 4000);
}

// "2026-12-16T10:15:30.123456" -> "December 16, 2026"
export function formatDate(value) {
  const date = new Date(String(value ?? "").slice(0, 23));
  if (Number.isNaN(date.getTime())) return "-";
  return date.toLocaleDateString(undefined, { year: "numeric", month: "long", day: "numeric" });
}


// ---------- Project Hub helpers ----------

// Creates an element. Text goes in through textContent, so user data can never inject HTML.
export function el(tag, className = "", text) {
  const node = document.createElement(tag);
  if (className) node.className = className;
  if (text !== undefined) node.textContent = text;
  return node;
}

export const plural = (count, word) => `${count} ${word}${count === 1 ? "" : "s"}`;

export function formatBytes(bytes) {
  if (!Number.isFinite(bytes) || bytes <= 0) return "0 B";
  const units = ["B", "KB", "MB", "GB"];
  const index = Math.min(Math.floor(Math.log(bytes) / Math.log(1024)), units.length - 1);
  const value = bytes / Math.pow(1024, index);
  return `${index === 0 ? value : value.toFixed(value >= 10 ? 0 : 1)} ${units[index]}`;
}

export function formatDateTime(value) {
  const date = new Date(String(value ?? "").slice(0, 23));
  if (Number.isNaN(date.getTime())) return "-";
  return date.toLocaleString(undefined, { dateStyle: "medium", timeStyle: "short" });
}

// A message that survives a page change (shown once as a toast on the next page).
const FLASH_KEY = "codenexa.flash";

export function setFlash(message, type = "success") {
  sessionStorage.setItem(FLASH_KEY, JSON.stringify({ message, type }));
}

export function showPendingFlash() {
  try {
    const flash = JSON.parse(sessionStorage.getItem(FLASH_KEY));
    sessionStorage.removeItem(FLASH_KEY);
    if (flash) showToast(flash.message, flash.type);
  } catch {
    sessionStorage.removeItem(FLASH_KEY);
  }
}

export function skippedNote(count) {
  return count > 0
    ? ` ${plural(count, "file")} skipped (unsupported type, over 2 MB, or inside ignored folders).`
    : "";
}