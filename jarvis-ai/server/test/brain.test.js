import test from "node:test";
import assert from "node:assert/strict";
import { normalizeQuestion, answerMessage, resolveSearchQuery } from "../src/brain.js";

test("removes wake word and polite prefix", () => {
  assert.equal(normalizeQuestion("Джарвис, объясни нейронные сети?"), "нейронные сети");
});

test("handles greeting without internet lookup", async () => {
  const result = await answerMessage("Привет");
  assert.match(result.reply, /JARVIS AI на связи/u);
  assert.deepEqual(result.sources, []);
  assert.equal(result.engine, "jarvis-core-0.2");
});

test("handles empty prompt", async () => {
  const result = await answerMessage("   ");
  assert.match(result.reply, /Задайте вопрос/u);
});

test("keeps a short follow-up connected to the previous topic", () => {
  const history = [{ question: "нейронные сети" }];
  assert.equal(
    resolveSearchQuery("подробнее", history),
    "нейронные сети. Уточняющий вопрос: подробнее"
  );
});

test("does not rewrite a new independent question", () => {
  assert.equal(resolveSearchQuery("погода в Амстердаме", [{ question: "нейронные сети" }]), "погода в Амстердаме");
});
