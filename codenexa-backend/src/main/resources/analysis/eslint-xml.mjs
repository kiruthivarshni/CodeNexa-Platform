// Trusted ESLint formatter: writes the report as XML for AnalysisEngine.
const clean = (v) => String(v ?? "")
  .replace(/[^\t\n\r\x20-\uD7FF\uE000-\uFFFD]/g, "")
  .replace(/[&<>"\t\n\r]/g, (c) => `&#${c.charCodeAt(0)};`);
const problem = (m) => `<problem rule="${clean(m.ruleId)}" severity="${m.severity}" fatal="${Boolean(m.fatal)}"`
  + ` line="${m.line || 1}" endline="${m.endLine || m.line || 1}" column="${m.column || 0}" message="${clean(m.message)}"/>`;
export default (results) => `<eslint>${results
  .map((r) => `<file name="${clean(r.filePath)}">${r.messages.map(problem).join("")}</file>`).join("")}</eslint>`;
