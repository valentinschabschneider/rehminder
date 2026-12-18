// Run with: node --test supabase/functions/parse-reminder/draft.test.ts
import { test } from "node:test";
import assert from "node:assert/strict";
import { checkRequest, localNow, type ModelAnswer, type ParseRequest, toDraft, toInstant } from "./draft.ts";

const request: ParseRequest = {
  text: "x",
  now: "2026-12-18T09:30:00+01:00",
  timeZone: "Europe/Vienna",
  language: "de",
  savedPlaces: ["Zuhause", "Arbeit"],
};

const empty: ModelAnswer = {
  title: null,
  notes: null,
  start: null,
  deadline: null,
  deadlineAction: "unknown",
  savedPlace: null,
  placeSearch: null,
  newPlace: null,
  placeTrigger: "unknown",
  arriveBy: null,
  travelMode: "unknown",
  repeat: "none",
  repeatDays: [],
};

test("local times become UTC, also across daylight saving", () => {
  assert.equal(toInstant("2026-12-18T23:00", "Europe/Vienna"), "2026-12-18T22:00:00.000Z");
  assert.equal(toInstant("2026-07-01T08:00", "Europe/Vienna"), "2026-07-01T06:00:00.000Z");
  assert.equal(toInstant("2027-03-28T12:00", "Europe/Vienna"), "2027-03-28T10:00:00.000Z");
  assert.equal(toInstant("2026-02-31T08:00", "Europe/Vienna"), null);
  assert.equal(toInstant("tomorrow", "Europe/Vienna"), null);
});

test("the model sees the user's local time and weekday", () => {
  assert.equal(localNow(request.now, request.timeZone), "Friday, 2026-12-18 09:30");
});

test("saved places match regardless of case, unknown ones become a search", () => {
  const saved = toDraft({ ...empty, savedPlace: "zuhause", placeTrigger: "arrive" }, request);
  assert.deepEqual(saved.place, { kind: "saved", name: "Zuhause" });
  assert.equal(saved.placeTrigger, "arrive");
  const other = toDraft({ ...empty, savedPlace: "Fitnessstudio" }, request);
  assert.deepEqual(other.place, { kind: "search", query: "Fitnessstudio" });
});

test("a personal place that isn't saved yet is set up by the user", () => {
  const draft = toDraft({ ...empty, newPlace: "Büro", placeTrigger: "leave" }, request);
  assert.deepEqual(draft.place, { kind: "new", name: "Büro" });
  assert.equal(draft.placeTrigger, "leave");
});

test("a trigger without a place and unknown values are dropped", () => {
  const draft = toDraft({ ...empty, title: "  Milch kaufen ", placeTrigger: "leave" }, request);
  assert.equal(draft.title, "Milch kaufen");
  assert.equal(draft.placeTrigger, null);
  assert.equal(draft.deadlineAction, null);
});

test("deadlines in the past or before the start are dropped", () => {
  assert.equal(toDraft({ ...empty, deadline: "2026-12-18T08:00" }, request).deadline, null);
  const draft = toDraft({ ...empty, start: "2026-12-18T20:00", deadline: "2026-12-18T19:00" }, request);
  assert.equal(draft.deadline, null);
  assert.equal(draft.notBefore, "2026-12-18T19:00:00.000Z");
});

test("a trip drops start and deadline and always means arriving", () => {
  const draft = toDraft({
    ...empty,
    savedPlace: "Arbeit",
    start: "2026-12-18T10:00",
    deadline: "2026-12-18T12:00",
    placeTrigger: "leave",
    arriveBy: "2026-12-18T11:00",
    travelMode: "bicycle",
  }, request);
  assert.equal(draft.arriveBy, "2026-12-18T10:00:00.000Z");
  assert.equal(draft.travelMode, "bicycle");
  assert.equal(draft.notBefore, null);
  assert.equal(draft.deadline, null);
  assert.equal(draft.placeTrigger, "arrive");
  assert.equal(toDraft({ ...empty, travelMode: "walk" }, request).travelMode, null);
});

test("bad requests are refused", () => {
  assert.equal(checkRequest(request), null);
  assert.notEqual(checkRequest({ ...request, text: " " }), null);
  assert.notEqual(checkRequest({ ...request, text: "a".repeat(501) }), null);
  assert.notEqual(checkRequest({ ...request, timeZone: "Mars/Base" }), null);
  assert.notEqual(checkRequest({ ...request, savedPlaces: [1] }), null);
});

test("repeats are returned as the app stores them, and need a time", () => {
  const repeat = (answer: Partial<ModelAnswer>) => toDraft({ ...empty, ...answer }, request).repeat;
  const start = "2026-12-22T07:00"; // a Tuesday
  assert.equal(repeat({ repeat: "daily", start }), "daily");
  assert.equal(repeat({ repeat: "weekly", start }), "weekly");
  assert.equal(repeat({ repeat: "weekly", repeatDays: ["TUESDAY"], start }), "weekly");
  assert.equal(repeat({ repeat: "weekly", repeatDays: ["FRIDAY", "TUESDAY"], start }), "weekly:TUESDAY,FRIDAY");
  assert.equal(repeat({ repeat: "yearly", deadline: start }), "yearly");
  assert.equal(repeat({ repeat: "none", start }), null);
  assert.equal(repeat({ repeat: "daily" }), null);
});
