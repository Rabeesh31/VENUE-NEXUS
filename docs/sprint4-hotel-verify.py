"""T-HTL-02 integration check. Use only a disposable test stay. Leaves it locked."""
import json
import os
import urllib.error
import urllib.request
from urllib.parse import urlsplit


def verify(base, scan, code):
    request = urllib.request.Request(
        base + "/api/v1/public/stays/verify",
        data=json.dumps({"scanContext": scan, "stayCode": code}).encode(),
        headers={"Content-Type": "application/json"},
    )
    try:
        with urllib.request.urlopen(request, timeout=10) as result:
            return result.status, json.load(result)
    except urllib.error.HTTPError as error:
        return error.code, json.load(error)


if __name__ == "__main__":
    if os.environ.get("DISPOSABLE_HOTEL_TEST") != "yes":
        raise SystemExit("Use a disposable test stay and set DISPOSABLE_HOTEL_TEST=yes.")
    base = os.environ["HOTEL_TEST_ORIGIN"].rstrip("/")
    origin = urlsplit(base)
    if origin.hostname not in {"localhost", "127.0.0.1"} or origin.scheme not in {"http", "https"}:
        raise SystemExit("Use the local test gateway.")
    code = os.environ["HOTEL_TEST_CODE"]
    scans = json.loads(os.environ["HOTEL_TEST_SCANS"])
    if len(scans) != 5 or not code.isdigit() or len(code) != 6:
        raise SystemExit("Supply five fresh QR contexts for the same room and one six-digit code.")
    wrong = "000000" if code != "000000" else "000001"
    status, body = verify(base, scans[0], code)
    if status not in (200, 201) or not body:
        raise AssertionError("The valid stay code was not accepted.")
    for i in range(1, 5):
        status, body = verify(base, scans[i], wrong if i < 4 else code)
        expected = {401: "STAY_CODE_INVALID", 423: "STAY_LOCKED"}
        allowed = (401,) if i < 3 else (401, 423) if i == 3 else (423,)
        if status not in allowed or body.get("code") != expected[status]:
            raise AssertionError(f"Unexpected response at lock check {i}, HTTP {status}")
    print("T-HTL-02 passed")
