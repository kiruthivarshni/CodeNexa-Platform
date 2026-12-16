import { getCurrentUser } from "../api/authApi.js";
import { requireAuth } from "../core/authGuard.js";
import { renderShell, updateShellUser } from "../core/layout.js";
import { getUser, updateStoredUser } from "../core/session.js";

if (requireAuth()) init();

async function init() {
  renderShell({ active: null, title: "Dashboard" });
  fillWelcome(getUser());
  document.body.hidden = false;

  try {
    // Asks the backend, which re-validates the token on its side.
    const user = await getCurrentUser();
    updateStoredUser(user);
    updateShellUser(user);
    fillWelcome(user);
  } catch (error) {
    // A 401 already redirected to Login; other errors (server down) keep the cached info.
    console.warn(error.message);
  }
}

function fillWelcome(user) {
  if (!user) return;
  document.getElementById("welcome-name").textContent = user.name;
  document.getElementById("user-email").textContent = user.email;
}