import { el } from "./utils.js";

// Click outside closes a dialog; Esc and outside-click are blocked while isBusy() is true (uploading).
export function setupDialog(dialog, isBusy = () => false) {
  dialog.addEventListener("click", (event) => {
    if (event.target === dialog && !isBusy()) dialog.close();
  });
  dialog.addEventListener("cancel", (event) => {
    if (isBusy()) event.preventDefault();
  });
}

// "Are you sure?" dialog. Resolves to true (confirmed) or false (cancelled).
export function confirmDialog({ title, message, confirmText = "Confirm", danger = false }) {
  return new Promise((resolve) => {
    const dialog = el("dialog", "modal");
    const body = el("div", "modal-body");
    const actions = el("div", "modal-actions");

    const cancel = el("button", "btn btn-secondary", "Cancel");
    cancel.type = "button";
    const confirm = el("button", `btn ${danger ? "btn-danger" : "btn-primary btn-auto"}`, confirmText);
    confirm.type = "button";

    actions.append(cancel, confirm);
    body.append(el("h2", "", title), el("p", "muted", message), actions);
    dialog.append(body);

    let result = false;
    cancel.addEventListener("click", () => dialog.close());
    confirm.addEventListener("click", () => {
      result = true;
      dialog.close();
    });
    setupDialog(dialog);
    dialog.addEventListener("close", () => {
      dialog.remove();
      resolve(result);
    });

    document.body.append(dialog);
    dialog.showModal();
    cancel.focus();
  });
}