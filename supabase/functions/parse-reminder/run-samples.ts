// Sends every sentence in samples.json to the locally served function and checks the answers.
// Needs `npm run db:start` and `npm run fn:serve` (which reads GEMINI_API_KEY from supabase/functions/.env).
// Run with: npm run fn:samples
import { execSync } from "node:child_process";
import { readFileSync } from "node:fs";
import { toInstant } from "./draft.ts";

type Expect = Partial<{
  title: string[];
  start: string | null;
  deadline: string | null;
  deadlineAction: string;
  place: string | null;
  placeTrigger: string;
  arriveBy: string | null;
  travelMode: string;
  repeat: string;
}>;

const data = JSON.parse(readFileSync(new URL("./samples.json", import.meta.url), "utf8"));

const env = Object.fromEntries(
  execSync("npx supabase status -o env", { encoding: "utf8" })
    .split(/\r?\n/)
    .map((line) => /^(\w+)="?(.*?)"?$/.exec(line))
    .filter((m): m is RegExpExecArray => m !== null)
    .map((m) => [m[1], m[2]]),
);
const url: string = env.API_URL;
const anonKey: string = env.ANON_KEY;
const serviceKey: string = env.SERVICE_ROLE_KEY;

// A throwaway user in the local database only.
const email = "samples@rehminder.test";
const password = "local-samples-only";
await fetch(`${url}/auth/v1/admin/users`, {
  method: "POST",
  headers: { apikey: serviceKey, Authorization: `Bearer ${serviceKey}`, "Content-Type": "application/json" },
  body: JSON.stringify({ email, password, email_confirm: true }),
});
const session = await fetch(`${url}/auth/v1/token?grant_type=password`, {
  method: "POST",
  headers: { apikey: anonKey, "Content-Type": "application/json" },
  body: JSON.stringify({ email, password }),
}).then((r) => r.json());
if (!session.access_token) throw new Error("Could not sign in the sample user");

// Signed out must be refused.
const anon = await fetch(`${url}/functions/v1/parse-reminder`, {
  method: "POST",
  headers: { Authorization: `Bearer ${anonKey}`, "Content-Type": "application/json" },
  body: JSON.stringify({ text: "x" }),
});
console.log(anon.status === 401 ? "✔ signed-out call refused" : `✘ signed-out call got ${anon.status}`);

const zone: string = data.timeZone;
const at = (local: string | null | undefined) => (local ? toInstant(local, zone) : null);
let passed = 0;
let failedFields = 0;
const times: number[] = [];

for (const sample of data.samples as { language: string; text: string; noSaved?: boolean; expect: Expect }[]) {
  const started = Date.now();
  const res = await fetch(`${url}/functions/v1/parse-reminder`, {
    method: "POST",
    headers: { Authorization: `Bearer ${session.access_token}`, "Content-Type": "application/json" },
    body: JSON.stringify({
      text: sample.text,
      now: data.now,
      timeZone: zone,
      language: sample.language,
      savedPlaces: sample.noSaved ? data.noSavedPlaces : data.savedPlaces[sample.language],
    }),
  });
  times.push(Date.now() - started);
  const draft = await res.json();
  const problems: string[] = [];
  if (!res.ok) problems.push(`HTTP ${res.status} ${JSON.stringify(draft)}`);
  else {
    const e = sample.expect;
    if (e.title && !e.title.some((w) => (draft.title ?? "").toLowerCase().includes(w))) problems.push("title");
    if ("start" in e && draft.notBefore !== at(e.start)) problems.push("start");
    if ("deadline" in e && draft.deadline !== at(e.deadline)) problems.push("deadline");
    if (e.deadlineAction && draft.deadlineAction !== e.deadlineAction) problems.push("deadlineAction");
    if ("place" in e) {
      const got = draft.place ? `${draft.place.kind}:${draft.place.name ?? draft.place.query}` : null;
      const ok = e.place === null ? got === null : got?.toLowerCase().includes(e.place!.toLowerCase());
      if (!ok) problems.push("place");
    }
    if (e.placeTrigger && draft.placeTrigger !== e.placeTrigger) problems.push("placeTrigger");
    // Every sentence that isn't a trip must not become one.
    if (draft.arriveBy !== at(e.arriveBy)) problems.push("arriveBy");
    if (e.travelMode && draft.travelMode !== e.travelMode) problems.push("travelMode");
    // Every sentence that doesn't say so must not repeat.
    if (draft.repeat !== (e.repeat ?? null)) problems.push("repeat");
  }
  failedFields += problems.length;
  if (problems.length === 0) passed++;
  console.log(`${problems.length ? "✘" : "✔"} [${sample.language}] ${sample.text}`);
  console.log(`    ${JSON.stringify(draft)}${problems.length ? `\n    wrong: ${problems.join(", ")}` : ""}`);
}

times.sort((a, b) => a - b);
console.log(
  `\n${passed}/${data.samples.length} sentences fully right, ${failedFields} wrong fields. ` +
    `Median ${times[Math.floor(times.length / 2)]} ms, slowest ${times.at(-1)} ms.`,
);
