import { createProject, listProjects } from "../api/projectApi.js";
import { requireAuth } from "../core/authGuard.js";
import { renderShell } from "../core/layout.js";
import { setupDialog } from "../core/modal.js";
import { createUploadPicker } from "../core/uploadPicker.js";
import {
  clearErrors, el, formatBytes, formatDate, plural, setFlash, setLoading,
  showBanner, showFieldErrors, showPendingFlash, skippedNote,
} from "../core/utils.js";

let projects = [];

if (requireAuth()) init();

async function init() {
  renderShell({ active: "project-hub", title: "Project Hub" });
  showPendingFlash();
  wireNewProjectDialog();
  document.getElementById("search").addEventListener("input", renderProjects);
  document.body.hidden = false;
  await loadProjects();
}

async function loadProjects() {
  try {
    projects = await listProjects();
  } catch (error) {
    showBanner(document.getElementById("page-content"), error.message);
  }
  document.getElementById("loading").hidden = true;
  renderProjects();
}

function renderProjects() {
  if (!document.getElementById("loading").hidden) return;

  const query = document.getElementById("search").value.trim().toLowerCase();
  const matches = projects.filter(
    (project) =>
      !query ||
      project.name.toLowerCase().includes(query) ||
      (project.description || "").toLowerCase().includes(query)
  );

  const grid = document.getElementById("project-grid");
  grid.replaceChildren(...matches.map(buildCard));
  grid.hidden = matches.length === 0;
  document.getElementById("empty-state").hidden = projects.length !== 0;
  document.getElementById("no-match").hidden = !(projects.length > 0 && matches.length === 0);
}

function buildCard(project) {
  const card = el("a", "project-card");
  card.href = `project-details.html?id=${encodeURIComponent(project.id)}`;
  card.append(el("h3", "", project.name));
  if (project.description) card.append(el("p", "", project.description));

  const meta = el("div", "meta-row");
  meta.append(
    el("span", "badge", `v${project.latestVersion}`),
    el("span", "", plural(project.latestFileCount, "file")),
    el("span", "", formatBytes(project.latestSizeBytes)),
    el("span", "", `Updated ${formatDate(project.updatedAt)}`)
  );
  card.append(meta);
  return card;
}

function wireNewProjectDialog() {
  const dialog = document.getElementById("new-project-dialog");
  const form = document.getElementById("new-project-form");
  const submit = document.getElementById("new-project-submit");
  const closeButton = form.querySelector("[data-close]");
  const progress = document.getElementById("new-project-progress");
  const bar = progress.querySelector(".progress-bar");
  const picker = createUploadPicker(document.getElementById("new-project-picker"));
  let busy = false;

  setupDialog(dialog, () => busy);
  closeButton.addEventListener("click", () => dialog.close());

  const open = () => {
    form.reset();
    clearErrors(form);
    picker.reset();
    progress.hidden = true;
    bar.style.width = "0";
    dialog.showModal();
    form.elements.namedItem("name").focus();
  };
  document.getElementById("new-project-btn").addEventListener("click", open);
  document.getElementById("empty-new-btn").addEventListener("click", open);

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
    const fileError = picker.validate();
    if (fileError) errors.files = fileError;
    if (Object.keys(errors).length > 0) {
      showFieldErrors(form, errors);
      return;
    }

    const body = new FormData();
    body.append("name", name);
    body.append("description", description);
    picker.appendTo(body);

    busy = true;
    closeButton.disabled = true;
    progress.hidden = false;
    setLoading(submit, true, "Uploading...");
    try {
      const result = await createProject(body, (percent) => {
        bar.style.width = `${percent}%`;
        if (percent >= 100) submit.textContent = "Processing...";
      });
      setFlash(`Project created.${skippedNote(result.skippedCount)}`);
      window.location.href = `project-details.html?id=${encodeURIComponent(result.projectId)}`;
    } catch (error) {
      showFieldErrors(form, error.fieldErrors || {});
      showBanner(form, error.message);
      busy = false;
      closeButton.disabled = false;
      progress.hidden = true;
      bar.style.width = "0";
      setLoading(submit, false);
    }
  });
}