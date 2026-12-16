import { requireAuth } from "../core/authGuard.js";
import { renderShell } from "../core/layout.js";

if (requireAuth()) {
  const { page, title } = document.body.dataset;
  renderShell({ active: page, title });
  document.body.hidden = false;
}