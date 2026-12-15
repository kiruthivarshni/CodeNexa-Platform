import { CONFIG } from "../config.js";

// Fills every <div data-brand></div> with the logo on the left and the name on the right.
export function renderBrand() {
  document.querySelectorAll("[data-brand]").forEach((element) => {
    const logo = document.createElement("img");
    logo.src = CONFIG.BRAND.LOGO_PATH;
    logo.alt = `${CONFIG.BRAND.NAME} logo`;
    logo.width = 36;
    logo.height = 36;

    const name = document.createElement("span");
    name.textContent = CONFIG.BRAND.NAME;

    element.replaceChildren(logo, name);
  });
}