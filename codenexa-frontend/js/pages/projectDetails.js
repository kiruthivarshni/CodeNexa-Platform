import { deleteProject, getProject, getVersion, updateProject, uploadVersion } from "../api/projectApi.js";
import { requireAuth } from "../core/authGuard.js";
import { renderShell } from "../core/layout.js";
import { confirmDialog, setupDialog } from "../core/modal.js";
import { createUploadPicker } from "../core/uploadPicker.js";
import {
  clearErrors, el, formatBytes, formatDate, formatDateTime, plural, setFlash, setLoading,
  showBanner, showFieldErrors, showPendingFlash, showToast, skippedNote,
} from "../core/utils.js";

const projectId = new URLSearchParams(window.location.search).get("id");
let project = null;

if (requireAuth()) init();

async function init() {
  renderShell({ active: "project-hub", title: "Project Details" });
  showPendingFlash();
  document.body.hidden = false;

  if (!/^\d+$/.test(projectId || "")) {
    showError("This project link is not valid.");
    return;
  }
  try {
    project = await getProject(projectId);
  } catch (error) {
    showError(error.status === 404 ? "Project not found. It may have been deleted." : error.message);
    return;
  }

  document.getElementById("details-content").hidden = false;
  renderProject();
  wireEditDialog();
  wireVersionDialog();
  wireDelete();
}

function showError(message) {
  const box = document.getElementById("details-error");
  box.textContent = message;
  box.hidden = false;
}

function renderProject() {
  document.title = `${project.name} | CodeNexa`;
  document.getElementById("project-name").textContent = project.name;
  document.getElementById("project-description").textContent = project.description || "No description.";
  document.getElementById("project-meta").textContent =
    `Created ${formatDate(project.createdAt)} | Last updated ${formatDate(project.updatedAt)} | ` +
    plural(project.versions.length, "version");
  renderVersions();
}

function renderVersions() {
  const body = document.getElementById("versions-body");
  body.replaceChildren();

  project.versions.forEach((version, index) => {
    const row = document.createElement("tr");

    const versionCell = el("td");
    versionCell.append(el("span", "badge", `v${version.versionNumber}`));
    if (index === 0) versionCell.append(" ", el("span", "hint", "latest"));

    const toggle = el("button", "btn btn-secondary btn-small", "View files");
    toggle.type = "button";
    const actionCell = el("td");
    actionCell.append(toggle);

    row.append(
      versionCell,
      el("td", "", formatDateTime(version.createdAt)),
      el("td", "", version.note || "-"),
      el("td", "", String(version.fileCount)),
      el("td", "", formatBytes(version.totalSizeBytes)),
      actionCell
    );

    const detailRow = document.createElement("tr");
    detailRow.hidden = true;
    const detailCell = el("td");
    detailCell.colSpan = 6;
    detailRow.append(detailCell);

    let loaded = false;
    toggle.addEventListener("click", async () => {
      if (!detailRow.hidden) {
        detailRow.hidden = true;
        toggle.textContent = "View files";
        return;
      }
      detailRow.hidden = false;
      toggle.textContent = "Hide files";
      if (loaded) return;

      detailCell.replaceChildren(el("p", "muted", "Loading files..."));
      try {
        const detail = await getVersion(project.id, version.versionNumber);
        detailCell.replaceChildren(buildFileTable(detail.files));
        loaded = true;
      } catch (error) {
        detailCell.replaceChildren(el("p", "field-error", error.message));
      }
    });

    body.append(row, detailRow);
  });
}

function buildFileTable(files) {
  const wrap = el("div", "file-list-wrap");
  const table = el("table", "table");

  const head = document.createElement("tr");
  ["Path", "Language", "Size"].forEach((label) => head.append(el("th", "", label)));
  const thead = document.createElement("thead");
  thead.append(head);

  const tbody = document.createElement("tbody");
  files.forEach((file) => {
    const row = document.createElement("tr");
    row.append(el("td", "mono", file.relativePath), el("td", "", file.language), el("td", "", formatBytes(file.sizeBytes)));
    tbody.append(row);
  });

  table.append(thead, tbody);
  wrap.append(table);
  return wrap;
}

function wireEditDialog() {
  const dialog = document.getElementById("edit-dialog");
  const form = document.getElementById("edit-form");
  const submit = document.getElementById("edit-submit");
  setupDialog(dialog);
  form.querySelector("[data-close]").addEventListener("click", () => dialog.close());

  document.getElementById("edit-btn").addEventListener("click", () => {
    clearErrors(form);
    form.elements.namedItem("name").value = project.name;
    form.elements.namedItem("description").value = project.description || "";
    dialog.showModal();
  });

  form.addEventListener("submit", async (event) => {
    event.preventDefault();
    clearErrors(form);

    const data = new FormData(form);
    const name = data.get("name").trim();
    const description = data.get("description").trim();

    const errors = {};
    if (!name) errors.name = "Project name is required.";
    else if (name.length > 100) errors.name = "Project name must be at most 100 characters.";
    if (description.length > 1000) errors.description = "Description must be at most 1000 characters.";
    if (Object.keys(errors).length > 0) {
      showFieldErrors(form, errors);
      return;
    }

    setLoading(submit, true, "Saving...");
    try {
      project = await updateProject(project.id, { name, description });
      renderProject();
      dialog.close();
      showToast("Project updated.");
    } catch (error) {
      showFieldErrors(form, error.fieldErrors || {});
      showBanner(form, error.message);
    } finally {
      setLoading(submit, false);
    }
  });
}

function wireVersionDialog() {
  const dialog = document.getElementById("version-dialog");
  const form = document.getElementById("version-form");
  const submit = document.getElementById("version-submit");
  const closeButton = form.querySelector("[data-close]");
  const progress = document.getElementById("version-progress");
  const bar = progress.querySelector(".progress-bar");
  const picker = createUploadPicker(document.getElementById("version-picker"));
  let busy = false;

  setupDialog(dialog, () => busy);
  closeButton.addEventListener("click", () => dialog.close());

  document.getElementById("upload-version-btn").addEventListener("click", () => {
    form.reset();
    clearErrors(form);
    picker.reset();
    progress.hidden = true;
    bar.style.width = "0";
    dialog.showModal();
  });

  form.addEventListener("submit", async (event) => {
    event.preventDefault();
    clearErrors(form);

    const note = new FormData(form).get("note").trim();
    const errors = {};
    if (note.length > 500) errors.note = "Note must be at most 500 characters.";
    const fileError = picker.validate();
    if (fileError) errors.files = fileError;
    if (Object.keys(errors).length > 0) {
      showFieldErrors(form, errors);
      return;
    }

    const body = new FormData();
    body.append("note", note);
    picker.appendTo(body);

    busy = true;
    closeButton.disabled = true;
    progress.hidden = false;
    setLoading(submit, true, "Uploading...");
    try {
      const result = await uploadVersion(project.id, body, (percent) => {
        bar.style.width = `${percent}%`;
        if (percent >= 100) submit.textContent = "Processing...";
      });
      dialog.close();
      showToast(`Version ${result.versionNumber} uploaded.${skippedNote(result.skippedCount)}`);
      try {
        project = await getProject(project.id);
        renderProject();
      } catch {
        showToast("Uploaded, but the page could not refresh. Reload to see the new version.", "error");
      }
    } catch (error) {
      showFieldErrors(form, error.fieldErrors || {});
      showBanner(form, error.message);
    } finally {
      busy = false;
      closeButton.disabled = false;
      progress.hidden = true;
      bar.style.width = "0";
      setLoading(submit, false);
    }
  });
}

function wireDelete() {
  document.getElementById("delete-btn").addEventListener("click", async () => {
    const confirmed = await confirmDialog({
      title: "Delete this project?",
      message:
        `"${project.name}" and all ${plural(project.versions.length, "version")} of its source code ` +
        "will be permanently deleted. This cannot be undone.",
      confirmText: "Delete project",
      danger: true,
    });
    if (!confirmed) return;

    try {
      await deleteProject(project.id);
      setFlash("Project deleted.");
      window.location.href = "project-hub.html";
    } catch (error) {
      showToast(error.message, "error");
    }
  });
}