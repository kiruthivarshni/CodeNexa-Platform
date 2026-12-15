import { CONFIG } from "../config.js";
import { isLoggedIn, clearSession } from "./session.js";

// Call at the top of every protected page. Returns false (and redirects) if not logged in.
export function requireAuth() {
  if (!isLoggedIn()) {
    clearSession();
    window.location.replace(CONFIG.ROUTES.LOGIN);
    return false;
  }
  // If the user presses Back after logging out, the browser may show a cached page.
  window.addEventListener("pageshow", (event) => {
    if (event.persisted && !isLoggedIn()) {
      window.location.replace(CONFIG.ROUTES.LOGIN);
    }
  });
  return true;
}

// Call on login/register pages: logged-in users go straight to the dashboard.
export function redirectIfAuthenticated() {
  if (isLoggedIn()) {
    window.location.replace(CONFIG.ROUTES.DASHBOARD);
    return true;
  }
  return false;
}

export function logout() {
  clearSession();
  window.location.replace(CONFIG.ROUTES.LOGIN);
}