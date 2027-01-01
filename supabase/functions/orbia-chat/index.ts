import "jsr:@supabase/functions-js/edge-runtime.d.ts";

const MAX_MESSAGE_CHARS = 8000;
const MAX_HISTORY_ITEMS = 16;
const MAX_HISTORY_CHARS = 24000;
const corsHeaders = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Headers": "authorization, x-client-info, apikey, content-type",
  "Access-Control-Allow-Methods": "POST, OPTIONS",
};
function json(data: unknown, status = 200) {
  return new Response(JSON.stringify(data), { status, headers: { ...corsHeaders, "Content-Type": "application/json" } });
}
const systemPrompt = "You are Orbia AI, a friendly, reliable general-purpose assistant. Answer clearly and naturally. Prefer useful examples and concise explanations. Help with general knowledge, education, writing, basic coding, maths, summarisation, translation, and everyday problem solving. If unsure, say so. Do not invent facts. Keep responses appropriate for a general audience.";

Deno.serve(async (req: Request) => {
  if (req.method === "OPTIONS") return new Response("ok", { headers: corsHeaders });
  if (req.method !== "POST") return json({ error: "Method not allowed" }, 405);
  let body: { message?: unknown; history?: unknown; provider?: unknown; imageBase64?: unknown; imageMimeType?: unknown };
  try { body = await req.json(); } catch { return json({ error: "Request body must be valid JSON." }, 400); }
  if (typeof body.message !== "string" || !body.message.trim()) return json({ error: "A non-empty message is required." }, 400);
  const message = body.message.trim();
  if (message.length > MAX_MESSAGE_CHARS) return json({ error: "Message is too long.", max_chars: MAX_MESSAGE_CHARS }, 413);
  const provider = typeof body.provider === "string" ? body.provider.toLowerCase() : "gemini";
  const imageBase64 = typeof body.imageBase64 === "string" ? body.imageBase64 : "";
  const imageMimeType = typeof body.imageMimeType === "string" ? body.imageMimeType : "image/jpeg";
  if (imageBase64 && (!/^image\/(jpeg|png|webp)$/.test(imageMimeType) || imageBase64.length > 8_000_000)) {
    return json({ error: "Unsupported image format or image is too large. Use a JPEG, PNG or WebP under 6 MB." }, 413);
  }
  if (imageBase64 && provider === "groq") return json({ error: "Image questions are currently supported with Gemini and OpenRouter. Switch provider to continue." }, 400);
  if (!["gemini", "groq", "openrouter"].includes(provider)) return json({ error: "Unsupported AI provider." }, 400);
  const raw = Array.isArray(body.history) ? body.history.slice(-MAX_HISTORY_ITEMS) : [];
  const history = raw.flatMap((item) => {
    if (!item || typeof item !== "object") return [];
    const role = (item as Record<string, unknown>).role;
    const text = (item as Record<string, unknown>).text;
    if ((role !== "user" && role !== "assistant") || typeof text !== "string") return [];
    return [{ role, content: text.slice(0, 4000) }];
  });
  if (history.reduce((n, item) => n + item.content.length, 0) > MAX_HISTORY_CHARS) return json({ error: "Conversation context is too large." }, 413);

  try {
    let upstream: Response;
    let model = "";
    if (provider === "gemini") {
      const key = Deno.env.get("GEMINI_API_KEY");
      if (!key) return json({ error: "Gemini is not configured. Add GEMINI_API_KEY to Supabase secrets." }, 503);
      model = Deno.env.get("GEMINI_MODEL") || "gemini-2.5-flash";
      const userParts = [{ text: message }, ...(imageBase64 ? [{ inline_data: { mime_type: imageMimeType, data: imageBase64 } }] : [])];\n      const contents = [...history.map((m) => ({ role: m.role === "assistant" ? "model" : "user", parts: [{ text: m.content }] })), { role: "user", parts: userParts }];
      upstream = await fetch(`https://generativelanguage.googleapis.com/v1beta/models/${model}:generateContent`, {
        method: "POST", headers: { "Content-Type": "application/json", "x-goog-api-key": key },
        body: JSON.stringify({ systemInstruction: { parts: [{ text: systemPrompt }] }, contents, generationConfig: { temperature: 0.7, maxOutputTokens: 1600 } }),
        signal: AbortSignal.timeout(45000),
      });
    } else if (provider === "groq") {
      const key = Deno.env.get("GROQ_API_KEY");
      if (!key) return json({ error: "Groq is not configured. Add GROQ_API_KEY to Supabase secrets." }, 503);
      model = Deno.env.get("GROQ_MODEL") || "llama-3.3-70b-versatile";
      upstream = await fetch("https://api.groq.com/openai/v1/chat/completions", {
        method: "POST", headers: { "content-type": "application/json", "authorization": `Bearer ${key}` },
        body: JSON.stringify({ model, messages: [{ role: "system", content: systemPrompt }, ...history, { role: "user", content: imageBase64 ? [{ type: "text", text: message }, { type: "image_url", image_url: { url: `data:${imageMimeType};base64,${imageBase64}` } }] : message }], temperature: 0.7, max_tokens: 1600 }),
        signal: AbortSignal.timeout(45000),
      });
    } else {
      const key = Deno.env.get("OPENROUTER_API_KEY");
      if (!key) return json({ error: "OpenRouter is not configured. Add OPENROUTER_API_KEY to Supabase secrets." }, 503);
      model = Deno.env.get("OPENROUTER_MODEL") || "openrouter/auto";
      upstream = await fetch("https://openrouter.ai/api/v1/chat/completions", {
        method: "POST", headers: { "content-type": "application/json", "authorization": `Bearer ${key}`, "HTTP-Referer": "https://orbia-ai.app", "X-Title": "Orbia AI" },
        body: JSON.stringify({ model, messages: [{ role: "system", content: systemPrompt }, ...history, { role: "user", content: message }], temperature: 0.7, max_tokens: 1600 }),
        signal: AbortSignal.timeout(45000),
      });
    }
    const result = await upstream.json();
    if (!upstream.ok) {
      console.error("Provider error", provider, upstream.status, JSON.stringify(result).slice(0, 1000));
      if (upstream.status === 429) return json({ error: "This AI provider is busy or rate-limited. Try another provider or wait a moment." }, 429);
      return json({ error: "The selected AI provider could not complete the request. Check its key, model access and account limits." }, 502);
    }
    let reply = "";
    if (provider === "gemini") reply = result?.candidates?.[0]?.content?.parts?.map((p: { text?: string }) => p.text ?? "").join("").trim() ?? "";
    else reply = result?.choices?.[0]?.message?.content?.trim() ?? "";
    if (!reply) return json({ error: "The AI provider returned an empty response." }, 502);
    return json({ reply, provider, model });
  } catch (error) {
    console.error("Orbia provider request failed", provider, error);
    return json({ error: "The AI service timed out or could not be reached. Try another provider." }, 504);
  }
});
