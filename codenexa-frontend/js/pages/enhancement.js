import { requireAuth } from "../core/authGuard.js";
import { renderShell } from "../core/layout.js";
import { el, setLoading } from "../core/utils.js";
import { request } from "../api/httpClient.js";
import { getHistory, getRun, getSource, explainIssue } from "../api/analysisApi.js";
import { CONFIG } from "../config.js";
import { getToken } from "../core/session.js";
import { fail, button, card, table, select, projectPicker } from "../core/analysisUi.js";

const content = document.getElementById("page-content");
const query = new URLSearchParams(location.search);

async function download(path, name) {
  const response = await fetch(CONFIG.API_BASE_URL + path, { headers: { Authorization: `Bearer ${getToken()}` } });
  if (!response.ok) throw new Error((await response.json().catch(() => null))?.message || "Download failed.");
  const link = el("a");
  link.href = URL.createObjectURL(await response.blob());
  link.download = name;
  link.click();
  setTimeout(() => URL.revokeObjectURL(link.href), 1000);
}

// Longest-common-subsequence line diff; returns [type, oldIndex, newIndex]
function diff(a, b) {
  const lcs = Array.from({ length: a.length + 1 }, () => new Int32Array(b.length + 1));
  for (let i = a.length - 1; i >= 0; i--) {
    for (let j = b.length - 1; j >= 0; j--) {
      lcs[i][j] = a[i] === b[j] ? lcs[i + 1][j + 1] + 1 : Math.max(lcs[i + 1][j], lcs[i][j + 1]);
    }
  }
  const out = [];
  let i = 0;
  let j = 0;
  while (i < a.length || j < b.length) {
    if (i < a.length && j < b.length && a[i] === b[j]) out.push(["same", i++, j++]);
    else if (j >= b.length || (i < a.length && lcs[i + 1][j] >= lcs[i][j + 1])) out.push(["del", i++, null]);
    else out.push(["add", null, j++]);
  }
  return out;
}

function panels(original, enhanced) {
  const a = original.split(/\r?\n/);
  const b = enhanced.split(/\r?\n/);
  if (a.length * b.length > 4e6) return el("p", "muted", "Too many lines to compare in the browser.");
  const left = el("pre", "code-pane");
  const right = el("pre", "code-pane");
  const all = el("pre", "code-pane");
  const row = (pane, n, text, kind) =>
    pane.append(el("div", `line ${kind}`, `${String(n ?? "").padStart(5)}  ${text}`));
  const ops = diff(a, b);
  // a deletion next to an addition is a modification
  const changed = ops.map(([t], k) => t === "add" && (ops[k - 1]?.[0] === "del" || ops[k + 1]?.[0] === "del"));
  ops.forEach(([t, i, j], k) => {
    if (i !== null) row(left, i + 1, a[i], t === "del" ? "del" : "");
    if (j !== null) row(right, j + 1, b[j], t === "add" ? (changed[k] ? "mod" : "add") : "");
    row(all, (i ?? j) + 1, `${t === "del" ? "-" : t === "add" ? "+" : " "} ${t === "add" ? b[j] : a[i]}`,
      t === "same" ? "" : t);
  });
  const grid = el("div", "compare-grid");
  [["Original", left], ["Enhanced", right]].forEach(([title, pane]) => {
    const box = el("div");
    box.append(el("h3", "", title), pane);
    grid.append(box);
  });
  const details = el("details");
  details.append(el("summary", "", "Diff view (- deleted, + added)"), all);
  const wrap = el("div");
  wrap.append(grid, details);
  return wrap;
}

async function showRun(body, runId, wanted) {
  const [{ issues, files }, saved] = await Promise.all([getRun(runId), request(`/enhancements/runs/${runId}`)]);
  const output = el("div");
  const file = select("File", files.map((f) => [f.file_path, f.file_path]), () => draw().catch(fail));
  if (files.some((f) => f.file_path === wanted)) file.node.value = wanted;

  async function draw() {
    const path = file.node.value;
    const own = issues.filter((i) => i.file_path === path);
    const explanation = el("div", "ai-text");
    const explain = async (issue) => {
      explanation.textContent = "Asking AI...";
      try {
        explanation.textContent = (await explainIssue(issue.id)).explanation;
      } catch (error) {
        explanation.textContent = "";
        fail(error);
      }
    };
    const found = card(`Issues (${own.length}), about ${own.reduce((n, i) => n + i.remediation_minutes, 0)} minutes`,
      table(["Line", "Severity", "Problem", "Code", "Minutes", ""], own.map((i) => [i.start_line, i.severity,
        `${i.rule_key}: ${i.message}`, el("code", "", i.code_snippet || ""), i.remediation_minutes,
        button("Explain and recommend", () => explain(i))])), explanation);
    const result = el("div");
    const { content: original } = await getSource(runId, path);
    const preview = (e) => {
      const actions = el("div", "toolbar");
      const decide = async (accept) => {
        try {
          await request(`/enhancements/${e.id}/decision?accept=${accept}`, { method: "POST" });
          await showRun(body, runId, path);
        } catch (error) {
          fail(error);
        }
      };
      const accept = button("Accept", () => decide(true), "btn btn-primary");
      accept.disabled = !e.validation_ok;
      const one = button("Download file", () =>
        download(`/enhancements/${e.id}/file`, path.split("/").pop()).catch(fail));
      one.disabled = e.status !== "ACCEPTED";
      actions.append(accept, button("Reject", () => decide(false)), one);
      result.replaceChildren(el("p", "muted", `${e.status}. ${e.validation_note}`), actions,
        panels(original, e.enhanced));
    };
    const history = saved.filter((e) => e.file_path === path);
    const start = button("Generate enhanced code (sends this file to OpenAI)", async () => {
      setLoading(start, true, "Generating...");
      try {
        const made = await request(`/enhancements/runs/${runId}?path=${encodeURIComponent(path)}`, { method: "POST" });
        saved.unshift(made);
        await draw();
      } catch (error) {
        fail(error);
      } finally {
        setLoading(start, false);
      }
    }, "btn btn-primary");
    const tracked = table(["Saved", "Status", ""], history.map((e) =>
      [e.created_at, e.status, button("Preview", () => preview(e))]));
    output.replaceChildren(found, card("Enhancement", start, tracked, result));
    if (history[0]) preview(history[0]);
  }

  const zip = button("Download project ZIP (accepted changes only)", () =>
    download(`/enhancements/runs/${runId}/zip`, "enhanced-project.zip").catch(fail));
  body.replaceChildren(file.wrap, zip, output);
  if (files.length) await draw();
}

async function showProject(projectId) {
  const runs = (await getHistory(projectId)).filter((r) => r.status !== "FAILED");
  const host = content.lastElementChild;
  if (!runs.length) {
    host.replaceChildren(card("No analysis yet", el("p", "muted", "Run an analysis in Code Intelligence first.")));
    return;
  }
  const body = el("div");
  const run = select("Analysis", runs.map((r) => [r.id, `v${r.version_number} - ${r.created_at}`]),
    (id) => showRun(body, id).catch(fail));
  if (runs.some((r) => String(r.id) === query.get("run"))) run.node.value = query.get("run");
  host.replaceChildren(run.wrap, body);
  await showRun(body, run.node.value, query.get("path"));
}

if (requireAuth()) {
  renderShell({ active: "enhancement-engine", title: "Enhancement Engine" });
  document.body.hidden = false;
  projectPicker(content, showProject).catch(fail);
}
