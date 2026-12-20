"""Gemini로 유튜브 영상을 분석해 신발 공장 용어 후보를 뽑는다 (GitHub Actions에서 실행).
입력: learn/queue.txt  (한 줄에 'URL | 주제' , # 주석)
출력: learn/candidates/<date>.json
"""
import json, os, sys, time, urllib.request, urllib.error, datetime, re

KEY = os.environ.get("GEMINI_API_KEY", "")
MODELS = [m for m in os.environ.get("LEARN_MODELS", "gemini-3.8-flash,gemini-2.5-flash").split(",") if m]
PROMPT = """You are building a glossary for a footwear (shoe) factory in Vietnam where Korean managers work with Vietnamese and Chinese staff.
Watch this video (audio, on-screen text and description) and extract ONLY terms or short phrases that are actually spoken or shown in the video and that are used on a shoe / garment / rubber / adhesive production floor.
Topic hint: {topic}

For each term give Korean, Vietnamese (with correct tone marks), Simplified Chinese, English and Japanese. Fill a language ONLY if it is shown/spoken in the video or you are certain of the standard industry term; otherwise leave it "".
Also flag words that speech recognition easily confuses (same sound, different tone) in "confusable".
Skip generic everyday words (hello, thank you, numbers) unless they are factory-specific phrases.
Return JSON: {{"video_title": "...", "language_of_video": "...", "terms": [{{"ko":"","vi":"","zh":"","en":"","ja":"","evidence":"mm:ss or on-screen/description quote (short)","confusable":"","confidence":"high|medium|low"}}]}}
At most 40 terms."""

def call(model, url, topic):
    body = {
        "contents": [{"parts": [{"file_data": {"file_uri": url}}, {"text": PROMPT.format(topic=topic)}]}],
        "generationConfig": {"temperature": 0.1, "responseMimeType": "application/json", "mediaResolution": "MEDIA_RESOLUTION_LOW"},
    }
    req = urllib.request.Request(
        f"https://generativelanguage.googleapis.com/v1beta/models/{model}:generateContent",
        data=json.dumps(body).encode(), headers={"Content-Type": "application/json", "x-goog-api-key": KEY})
    with urllib.request.urlopen(req, timeout=600) as r:
        j = json.load(r)
    text = "".join(p.get("text", "") for p in j["candidates"][0]["content"]["parts"])
    return json.loads(re.sub(r"^```json\s*|```$", "", text.strip()))

def main():
    if not KEY:
        sys.exit("GEMINI_API_KEY secret not set")
    lines = [l.strip() for l in open("learn/queue.txt", encoding="utf-8") if l.strip() and not l.startswith("#")]
    out = {"generated_at": datetime.datetime.utcnow().isoformat() + "Z", "videos": []}
    for line in lines:
        url, _, topic = [x.strip() for x in line.partition("|")]
        res = {"url": url, "topic": topic, "errors": []}
        for m in MODELS:
            try:
                t0 = time.time()
                res.update(call(m, url, topic or "shoe factory vocabulary"))
                res["model"] = m; res["seconds"] = round(time.time() - t0, 1)
                break
            except urllib.error.HTTPError as e:
                res["errors"].append(f"{m} HTTP {e.code}: {e.read().decode()[:300]}")
            except Exception as e:
                res["errors"].append(f"{m} {type(e).__name__}: {e}"[:300])
        print(url, "->", len(res.get("terms", [])), "terms", res["errors"])
        out["videos"].append(res)
    os.makedirs("learn/candidates", exist_ok=True)
    name = datetime.datetime.utcnow().strftime("%Y-%m-%d_%H%M") + ".json"
    with open(f"learn/candidates/{name}", "w", encoding="utf-8") as f:
        json.dump(out, f, ensure_ascii=False, indent=1)
    print("wrote", name)

main()
