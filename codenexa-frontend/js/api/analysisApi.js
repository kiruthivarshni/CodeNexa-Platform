import { request } from "./httpClient.js";

export const runAnalysis = (projectId, version) =>
  request(`/analysis/projects/${projectId}/versions/${version}`, { method: "POST" });
export const getHistory = (projectId) => request(`/analysis/projects/${projectId}/runs`);
export const getRun = (runId) => request(`/analysis/runs/${runId}`);
export const getSource = (runId, path) => request(`/analysis/runs/${runId}/source?path=${encodeURIComponent(path)}`);
export const compareRuns = (base, target) => request(`/analysis/compare?base=${base}&target=${target}`);
export const explainIssue = (issueId) => request(`/analysis/issues/${issueId}/explain`, { method: "POST" });
