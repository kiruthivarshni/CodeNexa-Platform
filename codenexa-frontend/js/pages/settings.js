import { requireAuth } from "../core/authGuard.js";
import { getTheme, renderShell, setTheme } from "../core/layout.js";
import { showToast } from "../core/utils.js";

if (requireAuth()) {
  renderShell({ active: null, title: "Settings" });

  const options = document.querySelectorAll('input[name="theme"]');
  options.forEach((option) => {
    option.checked = option.value === getTheme();
    option.addEventListener("change", () => {
      setTheme(option.value);
      showToast(`${option.value === "light" ? "Light" : "Dark"} theme applied.`);
    });
  });

  document.body.hidden = false;
}