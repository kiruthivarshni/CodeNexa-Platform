import { login } from "../api/authApi.js";
import { CONFIG } from "../config.js";
import { redirectIfAuthenticated } from "../core/authGuard.js";
import { renderBrand } from "../core/brand.js";
import { saveSession } from "../core/session.js";
import {
  clearErrors, isValidEmail, setLoading,
  setupPasswordToggles, showBanner, showFieldErrors,
} from "../core/utils.js";

if (!redirectIfAuthenticated()) {
  renderBrand();
  setupPasswordToggles();

  const form = document.getElementById("login-form");
  const submitButton = document.getElementById("submit-btn");

  const params = new URLSearchParams(window.location.search);
  if (params.get("registered") === "1") showBanner(form, "Account created. Please log in.", "success");
  if (params.get("expired") === "1") showBanner(form, "Your session expired. Please log in again.", "info");

  form.addEventListener("submit", async (event) => {
    event.preventDefault();
    clearErrors(form);

    const formData = new FormData(form);
    const data = { email: formData.get("email").trim(), password: formData.get("password") };

    const errors = {};
    if (!data.email) errors.email = "Email address is required.";
    else if (!isValidEmail(data.email)) errors.email = "Enter a valid email address.";
    if (!data.password) errors.password = "Password is required.";
    if (Object.keys(errors).length > 0) {
      showFieldErrors(form, errors);
      return;
    }

    setLoading(submitButton, true, "Logging in...");
    try {
      const result = await login(data);
      saveSession(result.token, result.user);
      window.location.replace(CONFIG.ROUTES.DASHBOARD);
    } catch (error) {
      showBanner(form, error.message);
      setLoading(submitButton, false);
    }
  });
}