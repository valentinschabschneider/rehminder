// Turns the model's answer into a reminder draft the app can trust. Runs on Deno and on Node (for tests).

export const MAX_TEXT_LENGTH = 500;
export const MAX_TITLE_LENGTH = 200;
const MAX_NOTES_LENGTH = 1000;
const MAX_PLACE_LENGTH = 100;
const MAX_SAVED_PLACES = 50;

export interface ParseRequest {
  text: string;
  /** The phone's current time as an ISO string with offset, e.g. 2026-12-18T09:30:00+01:00. */
  now: string;
  /** IANA time zone, e.g. Europe/Vienna. */
  timeZone: string;
  /** App language, e.g. de or en. */
  language: string;
  /** Names of the user's saved places, e.g. Home. */
  savedPlaces: string[];
}

/** What the model is asked to return. Times are local wall-clock times without an offset. */
export interface ModelAnswer {
  title: string | null;
  notes: string | null;
  start: string | null;
  deadline: string | null;
  deadlineAction: "ring" | "notify" | "unknown" | null;
  savedPlace: string | null;
  placeSearch: string | null;
  newPlace: string | null;
  placeTrigger: "arrive" | "leave" | "unknown" | null;
  arriveBy: string | null;
  travelMode: "drive" | "transit" | "bicycle" | "walk" | "unknown" | null;
  repeat: "none" | "daily" | "weekly" | "monthly" | "yearly" | null;
  /** Only for a weekly repeat. */
  repeatDays: string[] | null;
}

export const WEEKDAYS = ["MONDAY", "TUESDAY", "WEDNESDAY", "THURSDAY", "FRIDAY", "SATURDAY", "SUNDAY"];

/** What the app gets back. Every field may be null, which means "leave it as the form's default". */
export interface ReminderDraft {
  title: string | null;
  notes: string | null;
  /** UTC instant, ISO. */
  notBefore: string | null;
  /** UTC instant, ISO. */
  deadline: string | null;
  deadlineAction: "ring" | "notify" | null;
  place:
    | { kind: "saved"; name: string }
    | { kind: "search"; query: string }
    /** A personal place such as home that isn't saved yet; the user sets it up under this name. */
    | { kind: "new"; name: string }
    | null;
  placeTrigger: "arrive" | "leave" | null;
  /** "Be at the place by this time" (UTC instant, ISO). The app works out when to leave. */
  arriveBy: string | null;
  travelMode: "drive" | "transit" | "bicycle" | "walk" | null;
  /** As the app stores it: "daily", "weekly", "weekly:MONDAY,FRIDAY", "monthly" or "yearly". */
  repeat: string | null;
}

export const MODEL_SCHEMA = {
  type: "object",
  properties: {
    title: { type: ["string", "null"], description: "Short task, in the user's language." },
    notes: { type: ["string", "null"] },
    start: {
      type: ["string", "null"],
      description: "Local time YYYY-MM-DDTHH:MM before which nothing should happen.",
    },
    deadline: {
      type: ["string", "null"],
      description: "Local time YYYY-MM-DDTHH:MM by which the task must be done.",
    },
    deadlineAction: { type: "string", enum: ["ring", "notify", "unknown"] },
    savedPlace: {
      type: ["string", "null"],
      description: "Exactly one of the saved place names, or null.",
    },
    placeSearch: {
      type: ["string", "null"],
      description: "Shop or place to look up on a map, when it isn't a saved place.",
    },
    newPlace: {
      type: ["string", "null"],
      description: "Name for a personal place (home, work) that is meant but not among the saved places.",
    },
    placeTrigger: { type: "string", enum: ["arrive", "leave", "unknown"] },
    arriveBy: {
      type: ["string", "null"],
      description: "Local time YYYY-MM-DDTHH:MM by which the user has to be at the place.",
    },
    travelMode: { type: "string", enum: ["drive", "transit", "bicycle", "walk", "unknown"] },
    repeat: { type: "string", enum: ["none", "daily", "weekly", "monthly", "yearly"] },
    repeatDays: {
      type: "array",
      items: { type: "string", enum: WEEKDAYS },
      description: "The weekdays of a weekly repeat. Empty otherwise.",
    },
  },
  required: [
    "title",
    "notes",
    "start",
    "deadline",
    "deadlineAction",
    "savedPlace",
    "placeSearch",
    "newPlace",
    "placeTrigger",
    "arriveBy",
    "travelMode",
    "repeat",
    "repeatDays",
  ],
  additionalProperties: false,
} as const;

/** Returns an error message, or null when the request is usable. */
export function checkRequest(body: unknown): string | null {
  if (typeof body !== "object" || body === null) return "Body must be a JSON object";
  const r = body as Record<string, unknown>;
  if (typeof r.text !== "string" || r.text.trim() === "") return "text is required";
  if (r.text.length > MAX_TEXT_LENGTH) return `text is longer than ${MAX_TEXT_LENGTH} characters`;
  if (typeof r.now !== "string" || Number.isNaN(Date.parse(r.now))) return "now must be an ISO time";
  if (typeof r.timeZone !== "string" || !isTimeZone(r.timeZone)) return "timeZone is not known";
  if (typeof r.language !== "string" || !/^[a-z]{2,3}(-[A-Za-z0-9]+)*$/.test(r.language)) {
    return "language must be a language tag";
  }
  if (
    !Array.isArray(r.savedPlaces) || r.savedPlaces.length > MAX_SAVED_PLACES ||
    r.savedPlaces.some((p) => typeof p !== "string" || p.length > MAX_PLACE_LENGTH)
  ) return "savedPlaces must be a list of names";
  return null;
}

function isTimeZone(zone: string): boolean {
  try {
    new Intl.DateTimeFormat("en", { timeZone: zone });
    return true;
  } catch {
    return false;
  }
}

/** The current time as the user sees it, e.g. "Friday, 2026-12-18 09:30". */
export function localNow(now: string, timeZone: string): string {
  const parts = partsIn(new Date(now), timeZone);
  const weekday = new Intl.DateTimeFormat("en", { timeZone, weekday: "long" }).format(new Date(now));
  return `${weekday}, ${parts.year}-${pad(parts.month)}-${pad(parts.day)} ${pad(parts.hour)}:${pad(parts.minute)}`;
}

export function toDraft(answer: ModelAnswer, request: ParseRequest): ReminderDraft {
  const now = Date.parse(request.now);
  let arriveBy = toInstant(answer.arriveBy, request.timeZone);
  if (arriveBy && Date.parse(arriveBy) <= now) arriveBy = null;
  // A trip has its own times: the app works out when to leave.
  const notBefore = arriveBy ? null : toInstant(answer.start, request.timeZone);
  let deadline = arriveBy ? null : toInstant(answer.deadline, request.timeZone);
  // A deadline in the past or before the start can't be right; leave it to the user.
  if (deadline && (Date.parse(deadline) <= now || (notBefore && deadline <= notBefore))) deadline = null;

  const saved = matchSavedPlace(answer.savedPlace, request.savedPlaces);
  const search = clean(answer.placeSearch ?? (saved ? null : answer.savedPlace), MAX_PLACE_LENGTH);
  const unsaved = clean(answer.newPlace, MAX_PLACE_LENGTH);
  const place: ReminderDraft["place"] = saved
    ? { kind: "saved", name: saved }
    : search
    ? { kind: "search", query: search }
    : unsaved
    ? { kind: "new", name: unsaved }
    : null;

  return {
    title: clean(answer.title, MAX_TITLE_LENGTH),
    notes: clean(answer.notes, MAX_NOTES_LENGTH),
    notBefore,
    deadline,
    deadlineAction: answer.deadlineAction === "ring" || answer.deadlineAction === "notify"
      ? answer.deadlineAction
      : null,
    place,
    placeTrigger: arriveBy
      ? "arrive"
      : place && (answer.placeTrigger === "arrive" || answer.placeTrigger === "leave")
      ? answer.placeTrigger
      : null,
    arriveBy,
    travelMode: arriveBy && answer.travelMode && answer.travelMode !== "unknown" ? answer.travelMode : null,
    // The next times are counted from the same time as in the app.
    repeat: toRepeat(answer, deadline ?? arriveBy ?? notBefore, request.timeZone),
  };
}

function toRepeat(answer: ModelAnswer, anchor: string | null, timeZone: string): string | null {
  if (!anchor || !answer.repeat || answer.repeat === "none") return null;
  if (answer.repeat !== "weekly") return answer.repeat;
  const days = WEEKDAYS.filter((day) => answer.repeatDays?.includes(day));
  if (days.length === 7) return "daily";
  const weekday = new Intl.DateTimeFormat("en", { timeZone, weekday: "long" }).format(new Date(anchor));
  // The weekday of its own date is what a plain weekly repeat means.
  if (days.length === 0 || (days.length === 1 && days[0] === weekday.toUpperCase())) return "weekly";
  return `weekly:${days.join(",")}`;
}

function matchSavedPlace(name: string | null, saved: string[]): string | null {
  if (!name) return null;
  const wanted = name.trim().toLocaleLowerCase();
  return saved.find((s) => s.trim().toLocaleLowerCase() === wanted) ?? null;
}

function clean(value: string | null | undefined, max: number): string | null {
  if (typeof value !== "string") return null;
  const trimmed = value.trim().slice(0, max).trim();
  return trimmed === "" ? null : trimmed;
}

/** Converts a local wall-clock time like 2026-12-18T23:00 in the given zone to a UTC ISO instant. */
export function toInstant(local: string | null, timeZone: string): string | null {
  if (!local) return null;
  const m = /^(\d{4})-(\d{2})-(\d{2})[T ](\d{2}):(\d{2})/.exec(local.trim());
  if (!m) return null;
  const [y, mo, d, h, mi] = m.slice(1).map(Number);
  if (mo < 1 || mo > 12 || d < 1 || d > 31 || h > 23 || mi > 59) return null;
  const wall = Date.UTC(y, mo - 1, d, h, mi);
  // Guess with the offset at that moment, then correct once (handles daylight saving changes).
  let guess = wall - offsetMs(new Date(wall), timeZone);
  guess = wall - offsetMs(new Date(guess), timeZone);
  const back = partsIn(new Date(guess), timeZone);
  if (back.day !== d || back.month !== mo) return null; // e.g. 31 February
  return new Date(guess).toISOString();
}

function offsetMs(at: Date, timeZone: string): number {
  const p = partsIn(at, timeZone);
  return Date.UTC(p.year, p.month - 1, p.day, p.hour, p.minute, p.second) - Math.floor(at.getTime() / 1000) * 1000;
}

function partsIn(at: Date, timeZone: string) {
  const fmt = new Intl.DateTimeFormat("en-US", {
    timeZone,
    hourCycle: "h23",
    year: "numeric",
    month: "2-digit",
    day: "2-digit",
    hour: "2-digit",
    minute: "2-digit",
    second: "2-digit",
  });
  const get = (type: string) => Number(fmt.formatToParts(at).find((p) => p.type === type)!.value);
  return {
    year: get("year"),
    month: get("month"),
    day: get("day"),
    hour: get("hour"),
    minute: get("minute"),
    second: get("second"),
  };
}

const pad = (n: number) => String(n).padStart(2, "0");
