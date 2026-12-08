const API = "https://api.magichour.ai/v1";
const SETTINGS = {model: "ltx-2.5", resolution: "480p", end_seconds: 3, audio: true};
const EXPECTED_CREDITS = 72;
const json = (data, status = 200) => Response.json(data, {
    status, headers: {"Cache-Control": "no-store"},
});

class GatewayError extends Error {
    constructor(status, code) {
        super(code);
        this.status = status;
        this.code = code;
    }
}

async function magic(env, path, data) {
    const response = await fetch(API + path, {
        method: data ? "POST" : "GET",
        redirect: "error",
        headers: {
            Authorization: "Bearer " + env.MAGIC_HOUR_API_KEY,
            "Content-Type": "application/json",
        },
        body: data ? JSON.stringify(data) : undefined,
        signal: AbortSignal.timeout(15000),
    });
    if (response.status === 402) throw new GatewayError(402, "insufficient_credits");
    if (response.status === 429) throw new GatewayError(429, "provider_rate_limit");
    if (!response.ok) throw new GatewayError(502, "provider_unavailable");
    return response.json();
}

async function authorize(request, secret) {
    const header = request.headers.get("Authorization");
    if (!secret || secret.length < 32 || !header?.startsWith("Bearer ")) return false;
    const encoder = new TextEncoder();
    const [expected, actual] = await Promise.all([secret, header.slice(7)]
        .map(value => crypto.subtle.digest("SHA-256", encoder.encode(value))));
    const a = new Uint8Array(expected);
    const b = new Uint8Array(actual);
    let difference = 0;
    for (let i = 0; i < a.length; i++) difference |= a[i] ^ b[i];
    return difference === 0;
}

function basicAccount(account) {
    return ["basic", "free"].includes(String(account.tier).toLowerCase())
        && !account.subscription && ["inactive", "disabled", "off", "undefined"].includes(String(account.auto_reload?.status));
}

export default {
    async fetch(request, env) {
        if (!await authorize(request, env.BLOOD_LEGION_ACCESS_TOKEN)) {
            return json({error: "unauthorized"}, 401);
        }
        if (!env.MAGIC_HOUR_API_KEY) return json({error: "provider_not_configured"}, 503);
        const path = new URL(request.url).pathname;
        try {
            if (request.method === "GET" && path === "/v1/limits") {
                const account = await magic(env, "/account");
                return json({
                    credits: account.credits,
                    reference_cost: EXPECTED_CREDITS,
                    daily_claim: 100,
                    max_free_claims: 7,
                    free_mode_available: basicAccount(account),
                });
            }
            if (request.method === "POST" && path === "/v1/videos") {
                const raw = await request.text();
                if (raw.length > 8192) return json({error: "invalid_request"}, 400);
                let input;
                try { input = JSON.parse(raw); }
                catch { return json({error: "invalid_request"}, 400); }
                const prompt = typeof input?.prompt === "string" ? input.prompt.trim() : "";
                const ratio = input?.aspect;
                if (!prompt || [...prompt].length > 1200 || !["9:16", "16:9"].includes(ratio)) {
                    return json({error: "invalid_request"}, 400);
                }
                const account = await magic(env, "/account");
                if (!basicAccount(account)) return json({error: "free_plan_required"}, 409);
                if (!Number.isFinite(account.credits) || account.credits < EXPECTED_CREDITS) {
                    return json({error: "insufficient_credits"}, 402);
                }
                const job = await magic(env, "/text-to-video", {
                    ...SETTINGS, style: {prompt}, aspect_ratio: ratio, name: "BLOOD LEGION AI",
                });
                return json({id: job.id}, 202);
            }
            const jobPath = /^\/v1\/videos\/([A-Za-z0-9_-]{1,128})$/.exec(path);
            if (request.method === "GET" && jobPath) {
                const job = await magic(env, "/video-projects/" + jobPath[1]);
                const output = job.status === "complete" ? job.downloads?.[0]?.url : null;
                return json({status: job.status, url: output?.startsWith("https://") ? output : null});
            }
            return json({error: "not_found"}, 404);
        } catch (error) {
            if (error instanceof GatewayError) return json({error: error.code}, error.status);
            return json({error: "provider_unavailable"}, 502);
        }
    },
};
