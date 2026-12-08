const API = "https://api.magichour.ai/v1";
const AGNES = "https://apihub.agnes-ai.com";
const AGNES_MODEL = "agnes-video-2.5-flash";
const ID = /^[A-Za-z0-9_-]{1,128}$/;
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

async function providerRequest(url, key, data) {
    const response = await fetch(url, {
        method: data ? "POST" : "GET",
        redirect: "error",
        headers: {
            Authorization: "Bearer " + key,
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

function magic(env, path, data) {
    return providerRequest(API + path, env.MAGIC_HOUR_API_KEY, data);
}

function agnesEnabled(env) {
    return Boolean(env.AGNES_API_KEY && env.AGNES_FREE_ACCESS_CONFIRMED === "true");
}

async function startAgnes(env, prompt, ratio) {
    if (!agnesEnabled(env)) throw new GatewayError(503, "agnes_not_configured");
    const job = await providerRequest(AGNES + "/v1/videos", env.AGNES_API_KEY, {
        model: AGNES_MODEL, prompt, mode: "text", seconds: "4",
        size: "720P", aspect_ratio: ratio, n: 1,
    });
    if (typeof job.video_id !== "string" || !ID.test(job.video_id)) {
        throw new GatewayError(502, "provider_job_unknown");
    }
    return json({id: "agnes_" + job.video_id, provider: "agnes"}, 202);
}

async function pollAgnes(env, id) {
    if (!agnesEnabled(env)) throw new GatewayError(503, "agnes_not_configured");
    const query = new URLSearchParams({video_id: id, model_name: AGNES_MODEL});
    const job = await providerRequest(AGNES + "/agnesapi?" + query, env.AGNES_API_KEY);
    const status = job.status === "completed" ? "complete"
        : job.status === "failed" ? "error" : job.status;
    const output = status === "complete" && typeof job.url === "string" && job.url.startsWith("https://")
        ? job.url : null;
    return json({status, url: output});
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
        const path = new URL(request.url).pathname;
        try {
            if (request.method === "GET" && path === "/v1/limits") {
                if (!env.MAGIC_HOUR_API_KEY) return json({credits: null, agnes_available: agnesEnabled(env)});
                const account = await magic(env, "/account");
                return json({
                    agnes_available: agnesEnabled(env),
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
                const provider = input.provider ?? "magic";
                if (!["magic", "agnes", "auto"].includes(provider)) {
                    return json({error: "invalid_request"}, 400);
                }
                if (provider === "agnes") return await startAgnes(env, prompt, ratio);
                if (!env.MAGIC_HOUR_API_KEY) {
                    if (provider === "auto" && agnesEnabled(env)) return await startAgnes(env, prompt, ratio);
                    return json({error: "provider_not_configured"}, 503);
                }
                const account = await magic(env, "/account");
                if (!basicAccount(account)) return json({error: "free_plan_required"}, 409);
                if (!Number.isFinite(account.credits)) return json({error: "provider_unavailable"}, 502);
                if (account.credits < EXPECTED_CREDITS) {
                    if (provider === "auto" && agnesEnabled(env)) return await startAgnes(env, prompt, ratio);
                    return json({error: "insufficient_credits"}, 402);
                }
                let job;
                try {
                    job = await magic(env, "/text-to-video", {
                        ...SETTINGS, style: {prompt}, aspect_ratio: ratio, name: "BLOOD LEGION AI",
                    });
                } catch (error) {
                    if (error instanceof GatewayError && error.status === 402 && provider === "auto" && agnesEnabled(env)) {
                        return await startAgnes(env, prompt, ratio);
                    }
                    throw error;
                }
                if (typeof job.id !== "string" || !ID.test(job.id)) return json({error: "provider_job_unknown"}, 502);
                return json({id: job.id, provider: "magic"}, 202);
            }
            const jobPath = /^\/v1\/videos\/([A-Za-z0-9_-]{1,135})$/.exec(path);
            if (request.method === "GET" && jobPath) {
                if (jobPath[1].startsWith("agnes_")) return await pollAgnes(env, jobPath[1].slice(6));
                if (!env.MAGIC_HOUR_API_KEY) return json({error: "provider_not_configured"}, 503);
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
