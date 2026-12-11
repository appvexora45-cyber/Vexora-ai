const SESSION_KEY = "vexora.supabase.session.v1";

export class SupabaseRequestError extends Error {
  constructor(message, status, code = "") {
    super(message);
    this.name = "SupabaseRequestError";
    this.status = status;
    this.code = String(code).toLowerCase();
  }
}

export class SupabaseAuthClient {
  constructor({ url, publishableKey, storage = globalThis.localStorage, fetchImpl = globalThis.fetch } = {}) {
    if (!/^https:\/\//i.test(String(url ?? ""))) throw new TypeError("Supabase URL must use HTTPS.");
    if (!String(publishableKey ?? "").startsWith("sb_publishable_") && !String(publishableKey ?? "").startsWith("eyJ")) {
      throw new TypeError("A Supabase publishable key is required.");
    }
    if (typeof fetchImpl !== "function") throw new TypeError("Fetch is unavailable.");
    this.url = url.replace(/\/$/, "");
    this.key = publishableKey;
    this.storage = storage;
    this.fetchImpl = fetchImpl;
  }
  readSession() {
    try { return JSON.parse(this.storage?.getItem(SESSION_KEY) ?? "null"); }
    catch { return null; }
  }
  saveSession(session) {
    if (!session?.access_token || !session?.refresh_token) return null;
    const normalized = { ...session, expires_at: Number(session.expires_at) || Math.floor(Date.now() / 1000) + Number(session.expires_in || 3600) };
    this.storage?.setItem(SESSION_KEY, JSON.stringify(normalized));
    return normalized;
  }
  clearSession() { this.storage?.removeItem(SESSION_KEY); }
  async request(path, options = {}) {
    const response = await this.fetchImpl(this.url + path, {
      ...options,
      headers: { apikey: this.key, "Content-Type": "application/json", ...(options.headers ?? {}) }
    });
    let data = {};
    try { data = await response.json(); } catch {}
    if (!response.ok) {
      const code = data.error_code || data.code || data.error || "";
      throw new SupabaseRequestError(
        data.msg || data.message || data.error_description || data.error || "Supabase request failed (" + response.status + ").",
        response.status,
        code
      );
    }
    return data;
  }
  async getSession() {
    let session = this.readSession();
    if (!session) return null;
    if (Number(session.expires_at) > Math.floor(Date.now() / 1000) + 60) return session;
    if (!session.refresh_token) { this.clearSession(); return null; }
    try {
      const refreshed = await this.request("/auth/v1/token?grant_type=refresh_token", {
        method: "POST", body: JSON.stringify({ refresh_token: session.refresh_token })
      });
      session = this.saveSession(refreshed);
      return session;
    } catch (error) {
      const rejectedRefresh = error instanceof SupabaseRequestError &&
        error.status >= 400 && error.status <= 401 &&
        ["invalid_grant", "refresh_token_not_found", "refresh_token_already_used"].includes(error.code);
      if (rejectedRefresh) {
        this.clearSession();
        return null;
      }
      // A timeout, DNS failure, or temporary Supabase outage must not erase
      // the cached session. Callers can use it for local/offline behaviour.
      return session;
    }
  }
  async getAccessToken() {
    const session = await this.getSession();
    return session?.access_token ?? null;
  }
  async signIn(email, password) {
    const data = await this.request("/auth/v1/token?grant_type=password", {
      method: "POST", body: JSON.stringify({ email: String(email).trim(), password: String(password) })
    });
    return this.saveSession(data);
  }
  async signUp(email, password) {
    const data = await this.request("/auth/v1/signup", {
      method: "POST", body: JSON.stringify({ email: String(email).trim(), password: String(password) })
    });
    if (data.access_token && data.refresh_token) this.saveSession(data);
    return data;
  }
  async signOut() {
    const token = await this.getAccessToken();
    try {
      if (token) await this.request("/auth/v1/logout", { method: "POST", headers: { Authorization: "Bearer " + token }, body: "{}" });
    } finally { this.clearSession(); }
  }
  async user() {
    const token = await this.getAccessToken();
    if (!token) return null;
    return this.request("/auth/v1/user", { headers: { Authorization: "Bearer " + token } });
  }
}
