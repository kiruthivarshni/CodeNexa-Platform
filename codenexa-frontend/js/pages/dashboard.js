import { getCurrentUser } from "../api/authApi.js";
import { logout, requireAuth } from "../core/authGuard.js";
import { renderBrand } from "../core/brand.js";
import { getUser } from "../core/session.js";

if (requireAuth()) {
  renderBrand();
  document.getElementById("logout-btn").addEventListener("click", logout);
  init();
}

async function init() {
  let user = getUser();
  try {
    // Asks the backend, which re-validates the token on its side.
    user = await getCurrentUser();
  } catch (error) {
    // A 401 already redirected to Login. For other errors (e.g. server down), show cached info.
    console.warn(error.message);
  }

  if (user) {
    document.getElementById("welcome-name").textContent = user.name;
    document.getElementById("user-email").textContent = user.email;
    document.getElementById("header-user").textContent = user.name;
  }
  document.body.hidden = false;
}