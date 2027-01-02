import AsyncStorage from "@react-native-async-storage/async-storage";

const URL = "https://sxaxwqberfocfqkceeaa.supabase.co";
const KEY = "sb_publishable_pZ6R1E-Rl5C9sfG_S2UOXw_2UK0Y7mu";
const SESSION_KEY = "modi.auth.session.v1";
export type ModiSession = { access_token: string; refresh_token: string; user: { id: string; email?: string } };
async function request<T>(path: string, init: RequestInit = {}, token?: string): Promise<T> {
  const response = await fetch(URL + path, {
    ...init,
    headers: { apikey: KEY, "Content-Type": "application/json", ...(token ? { Authorization: "Bearer " + token } : {}), ...(init.headers || {}) },
  });
  const body = await response.json().catch(() => ({}));
  if (!response.ok) throw new Error(body.msg || body.message || body.error_description || body.error || "Request failed (" + response.status + ")");
  return body as T;
}
export async function getSession(): Promise<ModiSession | null> {
  const raw = await AsyncStorage.getItem(SESSION_KEY);
  if (!raw) return null;
  try {
    const session = JSON.parse(raw) as ModiSession;
    if (session.access_token && session.refresh_token) return session;
  } catch {}
  return null;
}
export async function saveSession(session: ModiSession) { await AsyncStorage.setItem(SESSION_KEY, JSON.stringify(session)); }
export async function clearSession() { await AsyncStorage.removeItem(SESSION_KEY); }
export async function signIn(email: string, password: string) {
  const data = await request<ModiSession>("/auth/v1/token?grant_type=password", { method: "POST", body: JSON.stringify({ email, password }) });
  await saveSession(data); return data;
}
export async function signUp(email: string, password: string) {
  return request<{ user?: { id: string; email?: string }; access_token?: string }>("/auth/v1/signup", { method: "POST", body: JSON.stringify({ email, password }) });
}
export async function verifySignup(email: string, token: string) {
  const data = await request<ModiSession>("/auth/v1/verify", { method: "POST", body: JSON.stringify({ email, token, type: "signup" }) });
  if (data.access_token) await saveSession(data);
  return data;
}
export async function sendReset(email: string) {
  await request("/auth/v1/recover", { method: "POST", body: JSON.stringify({ email }) });
}
export async function refreshSession(session: ModiSession) {
  const data = await request<ModiSession>("/auth/v1/token?grant_type=refresh_token", { method: "POST", body: JSON.stringify({ refresh_token: session.refresh_token }) });
  await saveSession(data); return data;
}
export async function askModi(session: ModiSession, message: string, history: { role: "user" | "assistant"; text: string }[], provider = "gemini") {
  try {
    return await request<{ reply: string; provider: string; model: string }>("/functions/v1/orbia-chat", {
      method: "POST", body: JSON.stringify({ message, history: history.slice(-16), provider }),
    }, session.access_token);
  } catch (error) {
    if (error instanceof Error && /401|jwt|token/i.test(error.message)) {
      const renewed = await refreshSession(session);
      return request<{ reply: string; provider: string; model: string }>("/functions/v1/orbia-chat", {
        method: "POST", body: JSON.stringify({ message, history: history.slice(-16), provider }),
      }, renewed.access_token);
    }
    throw error;
  }
}
