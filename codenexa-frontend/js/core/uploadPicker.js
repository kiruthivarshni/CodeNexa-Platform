import { CONFIG } from "../config.js";
import { el, formatBytes, plural } from "./utils.js";

const { MAX_FILE_BYTES, MAX_UPLOAD_BYTES, MAX_FILES, ALLOWED_EXTENSIONS, IGNORED_FOLDERS } = CONFIG.UPLOAD;

function extensionOf(name) {
  const dot = name.lastIndexOf(".");
  return dot > 0 ? name.slice(dot + 1).toLowerCase() : "";
}

// Same rules as the backend: allowed type, not too large, not inside an ignored folder.
function isAccepted({ file, path }) {
  if (/[\u0000-\u001f]/.test(path)) return false;
  const folders = path.split("/").slice(0, -1);
  if (folders.some((folder) => IGNORED_FOLDERS.includes(folder.toLowerCase()))) return false;
  const extension = extensionOf(file.name);
  if (extension === "zip") return true;
  return ALLOWED_EXTENSIONS.includes(extension) && file.size <= MAX_FILE_BYTES;
}

function fromInput(input) {
  return [...input.files].map((file) => ({ file, path: file.webkitRelativePath || file.name }));
}

// Reads files (and folders) dropped onto the page.
async function collectFromDrop(dataTransfer) {
  // Must be read right away, before any await: the browser clears the list afterwards.
  const entries = [...dataTransfer.items]
    .map((item) => (item.kind === "file" && item.webkitGetAsEntry ? item.webkitGetAsEntry() : null))
    .filter(Boolean);
  if (entries.length === 0) {
    return [...dataTransfer.files].map((file) => ({ file, path: file.name }));
  }
  const collected = [];
  for (const entry of entries) await walk(entry, collected);
  return collected;
}

async function walk(entry, collected) {
  if (entry.isFile) {
    const file = await new Promise((resolve, reject) => entry.file(resolve, reject));
    collected.push({ file, path: entry.fullPath.replace(/^\/+/, "") });
  } else if (entry.isDirectory) {
    const reader = entry.createReader();
    let batch;
    do {
      batch = await new Promise((resolve, reject) => reader.readEntries(resolve, reject));
      for (const child of batch) await walk(child, collected);
    } while (batch.length > 0);
  }
}

// Builds the drop area inside `container` and returns a small control object.
export function createUploadPicker(container) {
  let items = [];
  let skipped = 0;
  const knownPaths = new Set();

  const dropzone = el("div", "dropzone");
  dropzone.append(el("p", "", "Drag and drop a .zip file, source files or a folder here"));
  const actions = el("div", "dropzone-actions");
  const filesButton = el("button", "btn btn-secondary btn-small", "Choose zip or files");
  const folderButton = el("button", "btn btn-secondary btn-small", "Choose folder");
  filesButton.type = "button";
  folderButton.type = "button";
  actions.append(filesButton, folderButton);
  dropzone.append(actions);

  // No "name" attribute on purpose: these must not be submitted with the form.
  const filesInput = document.createElement("input");
  filesInput.type = "file";
  filesInput.multiple = true;
  filesInput.hidden = true;
  const folderInput = document.createElement("input");
  folderInput.type = "file";
  folderInput.multiple = true;
  folderInput.hidden = true;
  folderInput.setAttribute("webkitdirectory", "");

  const summary = el("div", "picker-summary");
  container.replaceChildren(dropzone, filesInput, folderInput, summary);

  filesButton.addEventListener("click", () => filesInput.click());
  folderButton.addEventListener("click", () => folderInput.click());
  filesInput.addEventListener("change", () => {
    add(fromInput(filesInput));
    filesInput.value = "";
  });
  folderInput.addEventListener("change", () => {
    add(fromInput(folderInput));
    folderInput.value = "";
  });

  ["dragenter", "dragover"].forEach((type) =>
    dropzone.addEventListener(type, (event) => {
      event.preventDefault();
      dropzone.classList.add("is-dragover");
    })
  );
  ["dragleave", "drop"].forEach((type) =>
    dropzone.addEventListener(type, (event) => {
      event.preventDefault();
      dropzone.classList.remove("is-dragover");
    })
  );
  dropzone.addEventListener("drop", async (event) => add(await collectFromDrop(event.dataTransfer)));

  function add(candidates) {
    for (const candidate of candidates) {
      if (!isAccepted(candidate)) {
        skipped++;
        continue;
      }
      const key = candidate.path.toLowerCase();
      if (knownPaths.has(key)) continue;
      knownPaths.add(key);
      items.push(candidate);
    }
    render();
  }

  function reset() {
    items = [];
    skipped = 0;
    knownPaths.clear();
    render();
  }

  function render() {
    summary.replaceChildren();
    if (items.length === 0 && skipped === 0) return;

    const total = items.reduce((sum, item) => sum + item.file.size, 0);
    summary.append(
      el("p", "", items.length > 0
        ? `${plural(items.length, "file")} selected (${formatBytes(total)})`
        : "No supported files in your selection.")
    );

    if (items.length > 0) {
      const list = el("ul", "picker-list");
      items.slice(0, 8).forEach((item) => list.append(el("li", "mono", item.path)));
      if (items.length > 8) list.append(el("li", "", `...and ${items.length - 8} more`));
      summary.append(list);
    }
    if (skipped > 0) {
      summary.append(
        el("p", "hint",
          `${plural(skipped, "file")} left out (unsupported type, over ${formatBytes(MAX_FILE_BYTES)}, ` +
          `or inside ignored folders such as .git and target).`)
      );
    }
    const clear = el("button", "btn btn-secondary btn-small", "Clear selection");
    clear.type = "button";
    clear.addEventListener("click", reset);
    summary.append(clear);
  }

  // Returns an error message, or null when the selection can be uploaded.
  function validate() {
    if (items.length === 0) return "Select a .zip file, source files or a folder.";
    if (items.length > MAX_FILES) return `Too many files (limit ${MAX_FILES}). Upload a .zip instead.`;
    const total = items.reduce((sum, item) => sum + item.file.size, 0);
    if (total > MAX_UPLOAD_BYTES) {
      return `The selection is ${formatBytes(total)}; the limit is ${formatBytes(MAX_UPLOAD_BYTES)}.`;
    }
    return null;
  }

  // Adds the files and their paths (one per line) to a FormData for the backend.
  function appendTo(formData) {
    items.forEach(({ file }) => formData.append("files", file, file.name));
    formData.append("paths", items.map((item) => item.path).join("\n"));
  }

  return { validate, appendTo, reset };
}