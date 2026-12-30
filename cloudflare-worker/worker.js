const ALLOWED_PATHS = new Set(["/mcp", "/status", "/phone-status", "/phone"]);
const DEFAULT_ALLOWED_ORIGINS = new Set(["https://muse.ai", "https://www.muse.ai"]);

function corsHeaders(origin) {
  if (!origin) return {};
  return {
    "Access-Control-Allow-Origin": origin,
    "Vary": "Origin",
    "Access-Control-Allow-Methods": "GET, POST, OPTIONS",
    "Access-Control-Allow-Headers": "Authorization, Content-Type, Accept, MCP-Protocol-Version, MCP-Session-Id, Last-Event-ID",
    "Access-Control-Max-Age": "86400",
  };
}

export default {
  async fetch(request, env) {
    const upstreamBase = (env.UPSTREAM_BASE || "").replace(/\/+$/, "");
    if (!upstreamBase) {
      return Response.json({ error: "missing_upstream_base_env" }, { status: 500 });
    }

    const url = new URL(request.url);
    const path = url.pathname.replace(/\/+$/, "") || "/";
    const origin = request.headers.get("Origin");

    if (path === "/" || path === "/health") {
      return Response.json(
        { ok: true, service: "MuseBridge", mcp: "/mcp", status: "/status" },
        { status: 200, headers: { "Cache-Control": "no-store" } }
      );
    }

    if (!ALLOWED_PATHS.has(path)) {
      return Response.json({ error: "not_found" }, { status: 404 });
    }

    if (request.method === "OPTIONS") {
      return new Response(null, { status: 204, headers: corsHeaders(origin) });
    }

    const upstreamUrl = upstreamBase + path + url.search;
    const headers = new Headers(request.headers);
    headers.delete("host");
    headers.delete("cf-connecting-ip");
    headers.delete("cf-ipcountry");
    headers.delete("cf-ray");
    headers.delete("cf-visitor");

    if (origin && !DEFAULT_ALLOWED_ORIGINS.has(origin)) {
      headers.delete("origin");
    }

    if (path === "/phone" && (request.headers.get("Upgrade") || "").toLowerCase() === "websocket") {
      headers.delete("origin");
      return fetch(upstreamUrl, { method: request.method, headers });
    }

    const init = {
      method: request.method,
      headers,
      redirect: "manual",
    };
    if (request.method !== "GET" && request.method !== "HEAD") {
      init.body = request.body;
    }

    const upstreamResp = await fetch(upstreamUrl, init);
    const outHeaders = new Headers(upstreamResp.headers);
    outHeaders.set("Cache-Control", "no-store");
    if (origin) {
      for (const [k, v] of Object.entries(corsHeaders(origin))) {
        outHeaders.set(k, v);
      }
    }
    return new Response(upstreamResp.body, {
      status: upstreamResp.status,
      statusText: upstreamResp.statusText,
      headers: outHeaders,
    });
  },
};
