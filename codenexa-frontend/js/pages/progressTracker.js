import { requireAuth } from "../core/authGuard.js";
import { renderShell } from "../core/layout.js";
import { getHistory } from "../api/analysisApi.js";
import { fail, card, projectPicker, historyTable, trends, comparison } from "../core/analysisUi.js";

const content = document.getElementById("page-content");
let latest = 0;

async function showProject(projectId) {
  const token = ++latest;
  const history = await getHistory(projectId);
  if (token !== latest) return;
  const view = (run) => location.assign(`code-intelligence.html?project=${projectId}&run=${run.id}`);
  content.lastElementChild.replaceChildren(trends(history, view),
    card("Analysis history", historyTable(history, view)), comparison(history));
}

if (requireAuth()) {
  renderShell({ active: "progress-tracker", title: "Progress Tracker" });
  document.body.hidden = false;
  projectPicker(content, showProject).catch(fail);
}
