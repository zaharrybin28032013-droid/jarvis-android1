import { searchKnowledge } from "./web-search.js";

const GREETINGS = /^(привет|здравствуй|здравствуйте|доброе утро|добрый день|добрый вечер|хай|hello|hi)[!. ]*$/iu;

export function normalizeQuestion(value) {
  return String(value ?? "")
    .replace(/^(джарвис[, ]*)/iu, "")
    .replace(/^(пожалуйста[, ]*|скажи[, ]*|объясни[, ]*|расскажи[, ]*)/iu, "")
    .trim()
    .replace(/[?!.]+$/u, "");
}

export async function answerMessage(message) {
  const question = normalizeQuestion(message);
  if (!question) {
    return { reply: "Я слушаю, сэр. Задайте вопрос.", sources: [], engine: "jarvis-rule-core-0.1" };
  }
  if (GREETINGS.test(question)) {
    return { reply: "Здравствуйте, сэр. JARVIS AI на связи. Что будем исследовать?", sources: [], engine: "jarvis-rule-core-0.1" };
  }

  const results = await searchKnowledge(question, 3);
  if (results.length === 0) {
    return {
      reply: "Сэр, я пока не нашёл материалов по этому запросу. Попробуйте уточнить формулировку. Сейчас я использую поиск по энциклопедическим материалам, а не полноценную обученную языковую нейросеть.",
      sources: [],
      engine: "jarvis-rule-core-0.1"
    };
  }

  const excerpts = results.map((item, index) => `${index + 1}. ${item.title}: ${item.snippet}`);
  return {
    reply: `Сэр, вот что удалось найти:\n\n${excerpts.join("\n\n")}\n\nЭто выдержки из найденных материалов, а не независимая проверка фактов. Источники приложены ниже.`,
    sources: results.map(({ title, url }) => ({ title, url })),
    engine: "jarvis-rule-core-0.1"
  };
}
