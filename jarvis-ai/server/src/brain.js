import { searchKnowledge } from "./web-search.js";

const ENGINE = "jarvis-core-0.2";
const GREETINGS = /^(привет|здравствуй|здравствуйте|доброе утро|добрый день|добрый вечер|хай|hello|hi)[!. ]*$/iu;
const FOLLOW_UP = /^(а\s+)?(подробнее|почему|зачем|как именно|что это|расскажи ещё|и что дальше|а дальше|продолжай|это|он|она|они|такой|такая)[?!., ]*$/iu;
const sessions = new Map();
const MAX_SESSIONS = 500;
const MAX_HISTORY = 8;

export function normalizeQuestion(value) {
  return String(value ?? "")
    .replace(/^(джарвис[, ]*)/iu, "")
    .replace(/^(пожалуйста[, ]*|скажи[, ]*|объясни[, ]*|расскажи[, ]*)/iu, "")
    .trim()
    .replace(/[?!.]+$/u, "");
}

export function resolveSearchQuery(question, history = []) {
  if (!FOLLOW_UP.test(question) || history.length === 0) return question;
  const previous = history[history.length - 1]?.question;
  // Keep vague follow-ups anchored to the prior topic; extra words can mislead search.
  return previous || question;
}

function rememberTurn(sessionId, question, reply, results = []) {
  if (!sessionId) return;
  if (!sessions.has(sessionId) && sessions.size >= MAX_SESSIONS) {
    sessions.delete(sessions.keys().next().value);
  }
  const history = sessions.get(sessionId) ?? [];
  history.push({ question, reply, results });
  sessions.set(sessionId, history.slice(-MAX_HISTORY));
}

export async function answerMessage(message, options = {}) {
  const question = normalizeQuestion(message);
  const sessionId = typeof options.sessionId === "string" && /^[a-zA-Z0-9_-]{1,64}$/u.test(options.sessionId)
    ? options.sessionId : "";
  const history = sessionId ? (sessions.get(sessionId) ?? []) : [];

  if (!question) {
    return { reply: "Я слушаю, сэр. Задайте вопрос.", sources: [], engine: ENGINE };
  }
  if (GREETINGS.test(question)) {
    const reply = "Здравствуйте, сэр. JARVIS AI на связи. Что будем исследовать?";
    rememberTurn(sessionId, question, reply);
    return { reply, sources: [], engine: ENGINE, sessionId: sessionId || undefined };
  }

  const previousTurn = history[history.length - 1];
  const isFollowUp = FOLLOW_UP.test(question) && Boolean(previousTurn);
  const searchQuery = resolveSearchQuery(question, history);
  // Reuse verified excerpts from the previous turn for short follow-ups.
  // This avoids losing context when the encyclopedia API briefly returns no hits.
  const results = isFollowUp && previousTurn.results?.length
    ? previousTurn.results
    : await searchKnowledge(searchQuery, 3);
  if (results.length === 0) {
    const reply = "Сэр, я пока не нашёл материалов по этому запросу. Попробуйте уточнить формулировку. Сейчас я использую собственную логику диалога и поиск по энциклопедическим материалам, а не обученную большую языковую нейросеть.";
    rememberTurn(sessionId, question, reply);
    return { reply, sources: [], engine: ENGINE, sessionId: sessionId || undefined };
  }

  const excerpts = results.map((item, index) => `${index + 1}. ${item.title}: ${item.snippet}`);
  const reply = `${isFollowUp ? "Сэр, продолжим тему предыдущего вопроса. Вот найденные материалы подробнее:" : "Сэр, вот что удалось найти:"}\n\n${excerpts.join("\n\n")}\n\nЭто выдержки из найденных материалов, а не независимая проверка фактов. Источники приложены ниже.`;
  rememberTurn(sessionId, question, reply, results);
  return {
    reply,
    sources: results.map(({ title, url }) => ({ title, url })),
    engine: ENGINE,
    sessionId: sessionId || undefined
  };
}
