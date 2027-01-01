import "jsr:@supabase/functions-js/edge-runtime.d.ts";

const GEMINI_MODEL = "gemini-2.5-flash";
const MAX_MESSAGE_CHARS = 8000;
const MAX_HISTORY_ITEMS = 16;
const MAX_HISTORY_CHARS = 24000;

const corsHeaders = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Headers": "authorization, x-client-info, apikey, content-type",
  "Access-Control-Allow-Methods": "POST, OPTIONS",
};

function json(data: unknown, status = 200) {
  return new Response(JSON.stringify(data), {
    status,
    headers: { ...corsHeaders, "Content-Type": "application/json" },
  });
}

Deno.serve(async (req: Request) => {
  if (req.method === "OPTIONS") return new Response("ok", { headers: corsHeaders });
  if (req.method !== "POST") return json({ error: "Method not allowed" }, 405);

  const geminiKey = Deno.env.get("GEMINI_API_KEY");
  if (!geminiKey) {
    return json({ error: "The Gemini service is not configured yet. Add GEMINI_API_KEY to the Supabase function secrets." }, 503);
  }

  let body: { message?: unknown; history?: unknown };
  try {
    body = await req.json();
  } catch {
    return json({ error: "Request body must be valid JSON." }, 400);
  }

  if (typeof body.message !== "string" || !body.message.trim()) {
    return json({ error: "A non-empty message is required." }, 400);
  }
  const message = body.message.trim();
  if (message.length > MAX_MESSAGE_CHARS) {
    return json({ error: `Message is too long. Maximum is ${MAX_MESSAGE_CHARS} characters.` }, 413);
  }

  const rawHistory = Array.isArray(body.history) ? body.history.slice(-MAX_HISTORY_ITEMS) : [];
  const history = rawHistory.flatMap((item) => {
    if (!item || typeof item !== "object") return [];
    const role = (item as Record<string, unknown>).role;
    const text = (item as Record<string, unknown>).text;
    if ((role !== "user" && role !== "assistant") || typeof text !== "string") return [];
    return [{ role: role === "assistant" ? "model" : "user", parts: [{ text: text.slice(0, 4000) }] }];
  });

  const historySize = history.reduce((sum, item) => sum + item.parts[0].text.length, 0);
  if (historySize > MAX_HISTORY_CHARS) {
    return json({ error: "Conversation context is too large. Start a new chat or shorten the history." }, 413);
  }

  const contents = [...history, { role: "user", parts: [{ text: message }] }];
  const endpoint = `https://generativelanguage.googleapis.com/v1beta/models/${GEMINI_MODEL}:generateContent`;

  try {
    const upstream = await fetch(endpoint, {
      method: "POST",
      headers: {
        "Content-Type": "application/json",
        "x-goog-api-key": geminiKey,
      },
      body: JSON.stringify({
        systemInstruction: {
          parts: [{
            text: "You are Orbia AI, a friendly and reliable general-purpose assistant. Answer clearly and naturally. Prefer simple explanations, useful examples, and concise responses. Help with general knowledge, everyday questions, education, writing, basic coding, maths, summarisation, translation, and ordinary problem solving. If unsure, say so. Do not invent facts. Keep the response appropriate for a general audience."
          }]
        },
        contents,
        generationConfig: {
          temperature: 0.7,
          maxOutputTokens: 1200,
        },
      }),
      signal: AbortSignal.timeout(45000),
    });

    const result = await upstream.json();
    if (!upstream.ok) {
      console.error("Gemini request failed", upstream.status, JSON.stringify(result).slice(0, 1500));
      const status = upstream.status === 429 ? 429 : 502;
      return json({ error: upstream.status === 429
        ? "Orbia is busy right now. Please wait a moment and try again."
        : "The AI service could not complete that request. Please try again." }, status);
    }

    const reply = result?.candidates?.[0]?.content?.parts
      ?.map((part: { text?: string }) => part.text ?? "")
      .join("")
      .trim();

    if (!reply) return json({ error: "The AI service returned an empty response. Please try again." }, 502);
    return json({ reply });
  } catch (error) {
    console.error("Orbia backend error", error);
    return json({ error: "The AI service timed out or could not be reached. Please try again." }, 504);
  }
});
