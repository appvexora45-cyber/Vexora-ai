export class SupabaseMemorySyncAdapter {
  constructor({ url, publishableKey, auth, fetchImpl = globalThis.fetch } = {}) {
    this.url = String(url ?? "").replace(/\/$/, "");
    this.key = publishableKey;
    this.auth = auth;
    this.fetchImpl = fetchImpl;
    if (!this.url || !this.key || !this.auth || typeof fetchImpl !== "function") throw new TypeError("Supabase memory sync configuration is incomplete.");
  }
  async headers(extra = {}) {
    const session = await this.auth.getSession();
    if (!session?.access_token || !session?.user?.id) throw new Error("Sign in to sync VEXORA memory.");
    return { apikey: this.key, Authorization: "Bearer " + session.access_token, "Content-Type": "application/json", ...extra };
  }
  async pullChanges(since = 0) {
    const sinceDate = new Date(Math.max(0, Number(since) || 0)).toISOString();
    const url = new URL(this.url + "/rest/v1/universal_memory_records");
    url.searchParams.set("select", "record,updated_at,deleted_at");
    url.searchParams.set("updated_at", "gte." + sinceDate);
    url.searchParams.set("order", "updated_at.asc");
    url.searchParams.set("limit", "1000");
    const response = await this.fetchImpl(url.href, { headers: await this.headers() });
    if (!response.ok) throw new Error("Memory download failed (" + response.status + ").");
    const rows = await response.json();
    if (!Array.isArray(rows)) throw new Error("Supabase returned an invalid memory response.");
    const session = await this.auth.getSession();
    if (!session?.user?.id) throw new Error("Sign in to sync VEXORA memory.");
    return rows.map(row => ({ ...row.record, ownerId: session.user.id, synced: true }));
  }
  async pushChanges(records) {
    if (!Array.isArray(records) || records.length > 1000) throw new TypeError("Sync batch must contain at most 1000 records.");
    if (!records.length) return true;
    const session = await this.auth.getSession();
    if (!session?.user?.id) throw new Error("Sign in to sync VEXORA memory.");
    if (records.some(record => record.ownerId !== session.user.id)) {
      throw new Error("Local memory kisi doosre ya local-only account ki hai; upload rok diya gaya.");
    }
    const syncable = records.filter(record => ["note", "message", "preference"].includes(record.kind));
    const unsupported = records.filter(record => record.kind !== "media" && !["note", "message", "preference"].includes(record.kind));
    if (unsupported.length) throw new TypeError("Unsupported universal memory record kind.");
    if (!syncable.length) return true;
    const rows = syncable.map(record => ({
      user_id: session.user.id,
      id: String(record.id),
      record: { ...record, synced: true },
      updated_at: new Date(Number(record.updatedAt) || Date.now()).toISOString(),
      deleted_at: record.deletedAt ? new Date(Number(record.deletedAt)).toISOString() : null
    }));
    const response = await this.fetchImpl(this.url + "/rest/v1/universal_memory_records?on_conflict=user_id,id", {
      method: "POST",
      headers: await this.headers({ Prefer: "resolution=merge-duplicates,return=minimal" }),
      body: JSON.stringify(rows)
    });
    if (!response.ok) throw new Error("Memory upload failed (" + response.status + ").");
    return true;
  }
}
