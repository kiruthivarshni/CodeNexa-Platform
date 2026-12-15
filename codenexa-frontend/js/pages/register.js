import { register } from "../api/authApi.js";
import { CONFIG } from "../config.js";
import { redirectIfAuthenticated } from "../core/authGuard.js";
import { renderBrand } from "../core/brand.js";
import {
  clearErrors, isValidEmail, isValidPassword, setLoading,
  setupPasswordToggles, showBanner, showFieldErrors,
} from "../core/utils.js";

if (!redirectIfAuthenticated()) {
  renderBrand();
  setupPasswordToggles();

  const form = document.getElementById("register-form");
  const submitButton = document.getElementById("submit-btn");

  form.addEventListener("submit", async (event) => {
    event.preventDefault();
    clearErrors(form);

    const formData = new FormData(form);
    const data = {
      name: formData.get("name").trim(),
      email: formData.get("email").trim(),
      password: formData.get("password"),
      confirmPassword: formData.get("confirmPassword"),
    };

    const errors = validate(data);
    if (Object.keys(errors).length > 0) {
      showFieldErrors(form, errors);
      return;
    }

    setLoading(submitButton, true, "Creating account...");
    try {
      await register(data);
      // Account created: send the user to Login with a success message.
      window.location.replace(`${CONFIG.ROUTES.LOGIN}?registered=1`);
    } catch (error) {
      if (Object.keys(error.fieldErrors || {}).length > 0) showFieldErrors(form, error.fieldErrors);
      showBanner(form, error.message);
      setLoading(submitButton, false);
    }
  });
}

function validate(data) {
  const errors = {};
  if (!data.name) errors.name = "Full name is required.";
  else if (data.name.length > 100) errors.name = "Name must be at most 100 characters.";

  if (!data.email) errors.email = "Email address is required.";
  else if (!isValidEmail(data.email)) errors.email = "Enter a valid email address.";

  if (!data.password) errors.password = "Password is required.";
  else if (!isValidPassword(data.password)) {
    errors.password = "Use 8 to 72 characters with at least one letter and one number.";
  }

  if (!data.confirmPassword) errors.confirmPassword = "Please confirm your password.";
  else if (data.password !== data.confirmPassword) errors.confirmPassword = "Passwords do not match.";
  return errors;
}