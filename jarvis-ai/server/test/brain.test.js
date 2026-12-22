import test from "node:test";
import assert from "node:assert/strict";
import { normalizeQuestion, answerMessage } from "../src/brain.js";

test("removes wake word and polite prefix", () => {
  assert.equal(normalizeQuestion("Джарвис, объясни нейронные сети?"), "нейронные сети");
});

test("handles greeting without internet lookup", async () => {
  const result = await answerMessage("Привет");
  assert.match(result.reply, /JARVIS AI на связи/u);
  assert.deepEqual(result.sources, []);
});

test("handles empty prompt", async () => {
  const result = await answerMessage("   ");
  assert.match(result.reply, /Задайте вопрос/u);
});
