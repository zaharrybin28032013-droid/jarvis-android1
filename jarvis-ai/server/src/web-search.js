const API = "https://ru.wikipedia.org/w/api.php";

export async function searchKnowledge(query, limit = 3) {
  const params = new URLSearchParams({
    action: "query", list: "search", srsearch: query.slice(0, 180),
    srlimit: String(Math.max(1, Math.min(limit, 5))), format: "json", utf8: "1"
  });
  const response = await fetch(`${API}?${params}`, {
    headers: { "User-Agent": "JARVIS-AI-Prototype/0.1 (educational project)" },
    signal: AbortSignal.timeout(9000)
  });
  if (!response.ok) throw new Error(`Knowledge search failed: ${response.status}`);
  const payload = await response.json();
  return (payload?.query?.search ?? [])
    .filter((item) => item.title && item.snippet)
    .slice(0, limit)
    .map((item) => ({
      title: item.title,
      snippet: item.snippet.replace(/<[^>]*>/gu, "").replace(/&quot;/gu, '"').replace(/&#39;/gu, "'").replace(/&amp;/gu, "&"),
      url: `https://ru.wikipedia.org/?curid=${item.pageid}`
    }));
}
