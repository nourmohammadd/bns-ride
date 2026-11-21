from flask import Flask, Response, request

from analyzer import analyze, to_text

app = Flask(__name__)
app.config["MAX_CONTENT_LENGTH"] = 10 * 1024 * 1024


@app.get("/health")
def health():
    return Response("ok\n", mimetype="text/plain")


@app.post("/analyze")
def analyze_route():
    file = request.files.get("file")
    if file is None:
        return Response("error=missing file\n", status=400, mimetype="text/plain")
    try:
        result = analyze(
            file.read(),
            request.form.get("docType", ""),
            request.form.get("expiryDate", ""),
            request.form.get("claimedNumber", ""),
            request.form.get("fullName", ""),
            request.form.get("familyName", ""),   # field 1 on the license, as printed (English)
            request.form.get("givenName", ""),    # field 2 on the license, as printed (English)
        )
    except ValueError as e:
        return Response(f"error={e}\n", status=400, mimetype="text/plain")
    return Response(to_text(result), mimetype="text/plain")


if __name__ == "__main__":
    from waitress import serve

    # only reachable from this computer
    serve(app, host="127.0.0.1", port=8090)