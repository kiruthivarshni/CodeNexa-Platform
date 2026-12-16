import { request } from "./httpClient.js";

export const updateProfile = (payload) => request("/users/me", { method: "PUT", body: payload });

export const changePassword = (payload) => request("/users/me/password", { method: "PUT", body: payload });