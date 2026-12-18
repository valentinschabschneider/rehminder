// Turns a spoken or typed sentence into a reminder draft. Only signed-in users may call it.
import { createClient } from "npm:@supabase/supabase-js@2";
import { checkRequest, MODEL_SCHEMA, type ModelAnswer, type ParseRequest, toDraft } from "./draft.ts";
import { SYSTEM_PROMPT, userPrompt } from "./prompt.ts";

const GEMINI_MODEL = Deno.env.get("GEMINI_MODEL") || "gemini-3.6-flash";

const supabase = createClient(
  Deno.env.get("SUPABASE_URL")!,
  Deno.env.get("SUPABASE_ANON_KEY")!,
);

Deno.serve(async (req) => {
  if (req.method !== "POST") return json({ error: "Use POST" }, 405);

  const token = req.headers.get("Authorization")?.replace(/^Bearer\s+/i, "");
  if (!token) return json({ error: "Sign in first" }, 401);
  const { data: claims, error: authError } = await supabase.auth.getClaims(token);
  if (authError || !claims?.claims?.sub || claims.claims.role !== "authenticated") {
    return json({ error: "Sign in first" }, 401);
  }

  let body: unknown;
  try {
    body = await req.json();
  } catch {
    return json({ error: "Body must be JSON" }, 400);
  }
  const problem = checkRequest(body);
  if (problem) return json({ error: problem }, 400);
  const request = body as ParseRequest;

  const apiKey = Deno.env.get("GEMINI_API_KEY");
  if (!apiKey) return json({ error: "Not configured" }, 503);

  // Counted as the user, so nobody can use up the calls of someone else.
  const { data: allowed, error: limitError } = await createClient(
    Deno.env.get("SUPABASE_URL")!,
    Deno.env.get("SUPABASE_ANON_KEY")!,
    { global: { headers: { Authorization: `Bearer ${token}` } } },
  ).rpc("count_parse_reminder_call").abortSignal(AbortSignal.timeout(5_000));
  if (limitError || typeof allowed !== "boolean") {
    console.error("limit check failed", limitError?.code);
    return json({ error: "Could not understand it right now" }, 503);
  }
  if (!allowed) return json({ error: "Daily limit reached" }, 429);

  const started = Date.now();
  const response = await fetch(
    `https://generativelanguage.googleapis.com/v1beta/models/${GEMINI_MODEL}:generateContent`,
    {
      method: "POST",
      headers: { "Content-Type": "application/json", "x-goog-api-key": apiKey },
      body: JSON.stringify({
        systemInstruction: { parts: [{ text: SYSTEM_PROMPT }] },
        contents: [{ role: "user", parts: [{ text: userPrompt(request) }] }],
        generationConfig: {
          temperature: 0,
          // Short sentences need no long reasoning, and the user is waiting.
          thinkingConfig: { thinkingLevel: "minimal" },
          responseMimeType: "application/json",
          responseJsonSchema: MODEL_SCHEMA,
        },
      }),
      signal: AbortSignal.timeout(15_000),
    },
  ).catch((e) => e as Error);

  if (response instanceof Error || !response.ok) {
    // Never log the user's text.
    console.error("model call failed", response instanceof Error ? response.name : response.status);
    return json({ error: "Could not understand it right now" }, 502);
  }

  const result = await response.json();
  const text = result?.candidates?.[0]?.content?.parts?.map((p: { text?: string }) => p.text ?? "").join("");
  let answer: ModelAnswer;
  try {
    answer = JSON.parse(text);
  } catch {
    console.error("model answer was not JSON");
    return json({ error: "Could not understand it right now" }, 502);
  }
  console.log("parsed", { model: GEMINI_MODEL, ms: Date.now() - started });
  return json(toDraft(answer, request), 200);
});

function json(body: unknown, status: number) {
  return new Response(JSON.stringify(body), {
    status,
    headers: { "Content-Type": "application/json" },
  });
}
