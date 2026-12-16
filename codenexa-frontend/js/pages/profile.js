import { getCurrentUser } from "../api/authApi.js";
import { changePassword, updateProfile } from "../api/userApi.js";
import { requireAuth } from "../core/authGuard.js";
import { renderShell, updateShellUser } from "../core/layout.js";
import { getUser, updateStoredUser } from "../core/session.js";
import {
  clearErrors, formatDate, isValidPassword, setLoading,
  setupPasswordToggles, showBanner, showFieldErrors, showToast,
} from "../core/utils.js";

if (requireAuth()) init();

async function init() {
  renderShell({ active: null, title: "Profile" });
  setupPasswordToggles();
  fillProfile(getUser());
  wireProfileForm();
  wirePasswordForm();
  document.body.hidden = false;

  try {
    const user = await getCurrentUser();
    updateStoredUser(user);
    updateShellUser(user);
    fillProfile(user);
  } catch (error) {
    showToast(error.message, "error");
  }
}

function fillProfile(user) {
  if (!user) return;
  document.getElementById("name").value = user.name;
  document.getElementById("email").value = user.email;
  document.getElementById("member-since").textContent = formatDate(user.createdAt);
}

function wireProfileForm() {
  const form = document.getElementById("profile-form");
  const button = document.getElementById("profile-submit");

  form.addEventListener("submit", async (event) => {
    event.preventDefault();
    clearErrors(form);

    const name = new FormData(form).get("name").trim();
    if (!name) {
      showFieldErrors(form, { name: "Full name is required." });
      return;
    }
    if (name.length > 100) {
      showFieldErrors(form, { name: "Name must be at most 100 characters." });
      return;
    }

    setLoading(button, true, "Saving...");
    try {
      const user = await updateProfile({ name });
      updateStoredUser(user);
      updateShellUser(user);
      fillProfile(user);
      showToast("Profile updated.");
    } catch (error) {
      showFieldErrors(form, error.fieldErrors || {});
      showBanner(form, error.message);
    } finally {
      setLoading(button, false);
    }
  });
}

function wirePasswordForm() {
  const form = document.getElementById("password-form");
  const button = document.getElementById("password-submit");

  form.addEventListener("submit", async (event) => {
    event.preventDefault();
    clearErrors(form);

    const formData = new FormData(form);
    const data = {
      currentPassword: formData.get("currentPassword"),
      newPassword: formData.get("newPassword"),
      confirmPassword: formData.get("confirmPassword"),
    };

    const errors = validatePasswords(data);
    if (Object.keys(errors).length > 0) {
      showFieldErrors(form, errors);
      return;
    }

    setLoading(button, true, "Updating...");
    try {
      await changePassword(data);
      form.reset();
      showToast("Password changed.");
    } catch (error) {
      showFieldErrors(form, error.fieldErrors || {});
      showBanner(form, error.message);
    } finally {
      setLoading(button, false);
    }
  });
}

function validatePasswords(data) {
  const errors = {};
  if (!data.currentPassword) errors.currentPassword = "Enter your current password.";

  if (!data.newPassword) errors.newPassword = "Enter a new password.";
  else if (!isValidPassword(data.newPassword)) {
    errors.newPassword = "Use 8 to 72 characters with at least one letter and one number.";
  } else if (data.newPassword === data.currentPassword) {
    errors.newPassword = "New password must be different from the current one.";
  }

  if (!data.confirmPassword) errors.confirmPassword = "Please confirm your new password.";
  else if (data.newPassword !== data.confirmPassword) errors.confirmPassword = "Passwords do not match.";
  return errors;
}