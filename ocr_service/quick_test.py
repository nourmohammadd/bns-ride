"""Checks ONE photo with a few questions. No Excel, no csv.

    python quick_test.py "C:\\photos\\license_1.jpg"

It asks what is written on the document, reads the photo, then tries the same photo with
deliberately wrong values to make sure the wrong ones are refused."""
import re
import sys
import time
from datetime import date, timedelta

import cv2
import numpy as np

from analyzer import _evaluate, read_texts


def parse_date(text):
    m = re.fullmatch(r"(\d{1,2})\s*[/.\-]\s*(\d{1,2})\s*[/.\-]\s*(\d{4})", text.strip())
    if not m:
        return None
    try:
        return date(int(m.group(3)), int(m.group(2)), int(m.group(1)))
    except ValueError:
        return None


def change_one_digit(number):
    chars = list(number)
    for i in range(len(chars) - 1, -1, -1):
        if chars[i].isdigit():
            chars[i] = str((int(chars[i]) + 1) % 10)
            break
    return "".join(chars)


def decide(r, doc_type):
    """Same rules as the server."""
    if r.expiry != "EXACT" or r.number != "EXACT":
        return "RETAKE"
    if not r.doc_type_evidence or (r.name_checked and r.name_matched < r.name_total):
        return "REVIEW"
    if doc_type == "DRIVING_LICENSE" and not r.name_checked:
        return "BASIC"
    return "VERIFIED"


def main():
    if len(sys.argv) < 2:
        sys.exit(__doc__)
    path = sys.argv[1].strip('"')
    img = cv2.imdecode(np.fromfile(path, dtype=np.uint8), cv2.IMREAD_COLOR)
    if img is None:
        sys.exit("Could not open the photo. Check the path.")

    print("1 = driving license, 2 = vehicle license")
    doc_type = "DRIVING_LICENSE" if input("Which document is in the photo? ").strip() == "1" else "VEHICLE_LICENSE"

    expiry = None
    while expiry is None:
        expiry = parse_date(input("Expiry date exactly as printed (day/month/year): "))
        if expiry is None:
            print("  I could not understand that date, try like 15/01/2028")

    if doc_type == "DRIVING_LICENSE":
        number = input("License number (field 5): ").strip()
        name = input("Name in Latin letters as on the license (Enter to skip): ").strip()
    else:
        number = input("Plate number as printed: ").strip()
        name = ""

    print("\nReading the photo, this takes a few seconds...")
    started = time.time()
    texts = read_texts(img)
    print(f"Done in {time.time() - started:.1f}s\n")

    scenarios = [
        ("The true values you typed", expiry, number, name, "VERIFIED" if (name or doc_type != "DRIVING_LICENSE") else "BASIC"),
        ("Expiry date one day off", expiry + timedelta(days=1), number, name, "RETAKE"),
        ("Number with one digit changed", expiry, change_one_digit(number), name, "RETAKE"),
    ]
    if doc_type == "DRIVING_LICENSE" and name:
        scenarios.append(("Someone else's name", expiry, number, "Bayan Hamdan", "REVIEW"))

    problems = 0
    for label, e, n, nm, expected in scenarios:
        r = _evaluate(texts, doc_type, e.isoformat(), n, nm)
        got = decide(r, doc_type)
        ok = got == expected
        problems += 0 if ok else 1
        print(f"{label:32} -> {got:9} (should be {expected:9}) {'OK' if ok else '<-- PROBLEM'}")

    print()
    if problems == 0:
        print("All good: true values pass, wrong values are refused.")
    else:
        print(f"{problems} problem(s). Send me this screen (it has no personal numbers).")


main()