import { el, formatDateTime, showToast } from "./utils.js";
import { listProjects } from "../api/projectApi.js";
import { compareRuns } from "../api/analysisApi.js";

export const show = (value, suffix = "") => (value === null || value === undefined ? "-" : `${value}${suffix}`);
export const fail = (error) => showToast(error.message, "error");

export function button(text, onClick, className = "btn btn-secondary") {
  const node = el("button", className, text);
  node.type = "button";
  node.addEventListener("click", onClick);
  return node;
}

export function card(title, ...children) {
  const node = el("section", "card analysis-card");
  node.append(el("h2", "", title), ...children);
  return node;
}

export function table(headers, rows) {
  const wrap = el("div", "table-wrap");
  const node = el("table", "data-table");
  const head = node.createTHead().insertRow();
  headers.forEach((h) => head.append(el("th", "", h)));
  const body = node.createTBody();
  rows.forEach((cells) => {
    const row = body.insertRow();
    cells.forEach((c) => row.insertCell().append(c instanceof Node ? c : String(c)));
  });
  wrap.append(node);
  return wrap;
}

export function select(label, options, onChange) {
  const wrap = el("label", "field", label);
  const node = el("select");
  options.forEach(([value, text]) => node.add(new Option(text, value)));
  if (onChange) node.addEventListener("change", () => onChange(node.value));
  wrap.append(node);
  return { wrap, node };
}

// Project drop-down that remembers the choice in the address (?project=ID)
export async function projectPicker(container, onPick) {
  const projects = await listProjects();
  if (!projects.length) {
    container.append(card("No projects yet", el("p", "muted", "Upload a project in Project Hub first.")));
    return;
  }
  const wanted = new URLSearchParams(location.search).get("project");
  const picker = select("Project", projects.map((p) => [p.id, p.name]), (id) => onPick(id).catch(fail));
  if (projects.some((p) => String(p.id) === wanted)) picker.node.value = wanted;
  const body = el("div");
  container.append(picker.wrap, body);
  await onPick(picker.node.value);
}

export function historyTable(runs, onView) {
  if (!runs.length) return el("p", "muted", "No analyses saved yet.");
  return table(
    ["Date", "Version", "Status", "Issues", "Critical / High / Medium / Low", "Debt (min)", "Score", ""],
    runs.map((r) => [
      formatDateTime(r.created_at), `v${r.version_number}`, r.status.replaceAll("_", " "), r.total_issues,
      `${r.critical_count} / ${r.high_count} / ${r.medium_count} / ${r.low_count}`,
      show(r.debt_minutes), show(r.quality_score), button("View", () => onView(r)),
    ]),
  );
}

const SVG = "http://www.w3.org/2000/svg";
function svg(tag, attributes, text) {
  const node = document.createElementNS(SVG, tag);
  Object.entries(attributes).forEach(([k, v]) => node.setAttribute(k, v));
  if (text !== undefined) node.textContent = text;
  return node;
}

function lineChart(title, runs, key, onView) {
  const box = el("div", "chart");
  box.append(el("h3", "", title));
  const points = runs.filter((r) => r[key] !== null);
  if (!points.length) {
    box.append(el("p", "muted", "No data yet."));
    return box;
  }
  const max = Math.max(...points.map((r) => Number(r[key])), 1);
  const x = (i) => (points.length === 1 ? 160 : 30 + (i * 270) / (points.length - 1));
  const y = (r) => 120 - (Number(r[key]) / max) * 100;
  const chart = svg("svg", { viewBox: "0 0 320 145", role: "img", "aria-label": title });
  chart.append(svg("text", { x: 0, y: 16 }, String(max)), svg("text", { x: 0, y: 124 }, "0"));
  chart.append(svg("polyline", { points: points.map((r, i) => `${x(i)},${y(r)}`).join(" ") }));
  points.forEach((r, i) => {
    const dot = svg("circle", { cx: x(i), cy: y(r), r: 5, tabindex: 0 });
    dot.append(svg("title", {}, `v${r.version_number}, ${formatDateTime(r.created_at)}: ${r[key]}`));
    dot.addEventListener("click", () => onView(r));
    dot.addEventListener("keydown", (e) => e.key === "Enter" && onView(r));
    chart.append(dot);
    if (points.length <= 8) chart.append(svg("text", { x: x(i) - 8, y: 140 }, `v${r.version_number}`));
  });
  box.append(chart);
  return box;
}

// Latest result of the two newest analyzed versions
function verdict(runs) {
  const byVersion = new Map(runs.map((r) => [r.version_number, r]));
  const [before, now] = [...byVersion.keys()].sort((a, b) => a - b).slice(-2).map((v) => byVersion.get(v));
  if (!now || before.quality_score === null || now.quality_score === null) {
    return el("p", "muted", "Analyze two versions to see whether quality is improving.");
  }
  const change = Math.round((now.quality_score - before.quality_score) * 100) / 100;
  const word = change > 0 ? "Improving" : change < 0 ? "Declining" : "Unchanged";
  return el("p", "", `${word}: quality score ${before.quality_score} (v${before.version_number}) to `
    + `${now.quality_score} (v${now.version_number}), debt ${before.debt_minutes} to ${now.debt_minutes} min.`);
}

export function trends(history, onView) {
  // Only fully completed runs, oldest first, so partial results do not look like improvements
  const runs = history.filter((r) => r.status === "COMPLETED").reverse();
  const grid = el("div", "chart-grid");
  [["Total issues", "total_issues"], ["Technical debt (minutes)", "debt_minutes"],
    ["Quality score", "quality_score"], ["Duplication %", "duplication_percentage"],
    ["Average complexity", "average_complexity"], ["Max complexity", "max_complexity"],
    ["Critical", "critical_count"], ["High", "high_count"], ["Medium", "medium_count"], ["Low", "low_count"],
    ["Maintainability debt ratio % (lower is better)", "debt_ratio"]]
    .forEach(([title, key]) => grid.append(lineChart(title, runs, key, onView)));
  return card("Trends", verdict(runs), grid);
}

const METRICS = [["Total issues", "total_issues"], ["Critical", "critical_count"], ["High", "high_count"],
  ["Medium", "medium_count"], ["Low", "low_count"], ["Debt (min)", "debt_minutes"],
  ["Duplication %", "duplication_percentage"], ["Average complexity", "average_complexity"],
  ["Max complexity", "max_complexity"], ["Quality score", "quality_score"]];

export function comparison(history) {
  const usable = history.filter((r) => r.status.startsWith("COMPLETED"));
  if (usable.length < 2) return card("Compare analyses", el("p", "muted", "Analyze at least two versions to compare."));
  const options = usable.map((r) => [r.id, `v${r.version_number} - ${formatDateTime(r.created_at)}`]);
  const base = select("Older", options);
  const target = select("Newer", options);
  base.node.selectedIndex = 1;
  const output = el("div");
  const go = button("Compare", async () => {
    try {
      const data = await compareRuns(base.node.value, target.node.value);
      output.replaceChildren(table(["Metric", "Older", "Newer", "Change"], METRICS.map(([label, key]) => {
        const a = data.base[key];
        const b = data.target[key];
        const change = a === null || b === null ? "-" : `${b - a > 0 ? "+" : ""}${Math.round((b - a) * 100) / 100}`;
        return [label, show(a), show(b), change];
      })));
      output.append(el("p", "muted", `Issues compared for: ${data.tools.join(", ") || "no common tool"}`));
      [["New", data.added], ["Resolved", data.resolved], ["Remaining", data.remaining]].forEach(([label, list]) => {
        const details = el("details");
        details.append(el("summary", "", `${label} issues (${list.length})`), table(
          ["Severity", "Tool / rule", "File and line", "Message"],
          list.map((i) => [i.severity, `${i.tool} / ${i.rule_key}`, `${i.file_path}:${i.start_line}`, i.message])));
        output.append(details);
      });
    } catch (error) {
      fail(error);
    }
  }, "btn btn-primary");
  const controls = el("div", "toolbar");
  controls.append(base.wrap, target.wrap, go);
  return card("Compare analyses", controls, output);
}
