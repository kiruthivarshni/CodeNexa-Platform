import { request, upload } from "./httpClient.js";

export const listProjects = () => request("/projects");

export const getProject = (id) => request(`/projects/${id}`);

export const updateProject = (id, payload) => request(`/projects/${id}`, { method: "PUT", body: payload });

export const deleteProject = (id) => request(`/projects/${id}`, { method: "DELETE" });

export const getVersion = (id, versionNumber) => request(`/projects/${id}/versions/${versionNumber}`);

export const createProject = (formData, onProgress) => upload("/projects", formData, { onProgress });

export const uploadVersion = (id, formData, onProgress) =>
  upload(`/projects/${id}/versions`, formData, { onProgress });