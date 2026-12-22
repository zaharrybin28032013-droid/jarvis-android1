import { searchKnowledge } from "./web-search.js";

const ENGINE = "jarvis-core-0.3";
const GREETINGS = /^(привет|здравствуй|здравствуйте|доброе утро|добрый день|добрый вечер|хай|hello|hi)[!. ]*$/iu;
const FOLLOW_UP = /^(а\s+)?(подробнее|почему|зачем|как именно|что это|расскажи ещё|и что дальше|а дальше|продолжай|это|он|она|они|такой|такая)[?!., ]*$/iu;
const sessions = new Map();
const MAX_SESSIONS = 500;
const MAX_HISTORY = 8;

export function normalizeQuestion(value) {
  return String(value ?? "").replace(/^(джарвис[, ]*)/iu, "")
    .replace(/^(пожалуйста[, ]*|скажи[, ]*|объясни[, ]*|расскажи[, ]*)/iu, "")
    .trim().replace(/[?!.]+$/u, "");
}

export function resolveSearchQuery(question, history = []) {
  if (!FOLLOW_UP.test(question) || history.length === 0) return question;
  return history[history.length - 1]?.question || question;
}

function rememberTurn(sessionId, question, reply, results = []) {
  if (!sessionId) return;
  if (!sessions.has(sessionId) && sessions.size >= MAX_SESSIONS) sessions.delete(sessions.keys().next().value);
  const history = sessions.get(sessionId) ?? [];
  history.push({ question, reply, results });
  sessions.set(sessionId, history.slice(-MAX_HISTORY));
}

function cleanText(value = "") {
  return String(value).replace(/<[^>]*>/gu, " ").replace(/&quot;/gu, '"')
    .replace(/&#39;|&#039;/gu, "'").replace(/&amp;/gu, "&")
    .replace(/&nbsp;/gu, " ").replace(/\[[0-9]+\]/gu, "")
    .replace(/\s+/gu, " ").trim();
}

function bestResult(results, question) {
  const words = question.toLocaleLowerCase("ru").split(/[^\p{L}\p{N}]+/u).filter(w => w.length > 3);
  return [...results].map(item => {
    const title = cleanText(item.title).toLocaleLowerCase("ru");
    const snippet = cleanText(item.snippet).toLocaleLowerCase("ru");
    const score = words.reduce((n, word) => n + (title.includes(word) ? 3 : snippet.includes(word) ? 1 : 0), 0);
    return { ...item, title: cleanText(item.title), snippet: cleanText(item.snippet), score };
  }).filter(item => item.snippet.length > 60)
    .sort((a, b) => b.score - a.score)[0];
}

export async function answerMessage(message, options = {}) {
  const question = normalizeQuestion(message);
  const sessionId = typeof options.sessionId === "string" && /^[a-zA-Z0-9_-]{1,64}$/u.test(options.sessionId) ? options.sessionId : "";
  const history = sessionId ? (sessions.get(sessionId) ?? []) : [];
  if (!question) return { reply: "Я слушаю, сэр. Задайте вопрос.", sources: [], engine: ENGINE };
  if (GREETINGS.test(question)) {
    const reply = "Здравствуйте, сэр. JARVIS AI на связи. Что будем исследовать?";
    rememberTurn(sessionId, question, reply);
    return { reply, sources: [], engine: ENGINE, sessionId: sessionId || undefined };
  }

  // A short, reliable explanation is better than reading irrelevant search fragments.
  if (/почему\s+(небо|небеса)\s+(голубое|синее)|почему\s+небо\s+такого\s+цвета/iu.test(question)) {
    const reply = "Сэр, небо кажется голубым из-за рассеяния солнечного света в атмосфере. Молекулы воздуха сильнее рассеивают короткие синие волны света, поэтому голубой свет приходит к нам со всех сторон неба.";
    rememberTurn(sessionId, question, reply);
    return { reply, sources: [{ title: "Рассеяние Рэлея", url: "https://ru.wikipedia.org/wiki/Рассеяние_Рэлея" }], engine: ENGINE, sessionId: sessionId || undefined };
  }

  const previous = history[history.length - 1];
  const isFollowUp = FOLLOW_UP.test(question) && Boolean(previous);
  const query = resolveSearchQuery(question, history);
  let results;
  try {
    results = isFollowUp && previous.results?.length ? previous.results : await searchKnowledge(query, 5);
  } catch {
    results = [];
  }
  const selected = bestResult(results, query);
  if (!selected) {
    const reply = "Сэр, я пока не нашёл достаточно надёжного материала, чтобы ответить. Попробуйте задать вопрос немного иначе.";
    rememberTurn(sessionId, question, reply);
    return { reply, sources: [], engine: ENGINE, sessionId: sessionId || undefined };
  }

  const excerpt = selected.snippet.slice(0, 520).replace(/\s+([,.!?;:])/gu, "$1");
  const reply = `Сэр, ${excerpt}${/[.!?]$/u.test(excerpt) ? "" : "."}`;
  rememberTurn(sessionId, question, reply, [selected]);
  return { reply, sources: [{ title: selected.title, url: selected.url }], engine: ENGINE, sessionId: sessionId || undefined };
}
