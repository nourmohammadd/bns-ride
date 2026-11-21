"""Builds the layout template of the driving license from ONE clear photo of a real card.

    python make_template.py "C:\\path\\to\\license.png"

The photo must be cropped to the card itself (no table, no screen frame, no buttons around it).
The face photo, the names, the dates and the numbers are erased before the template is saved,
but ALWAYS open templates/driving_license.png and look at it yourself before you put it in git:
if anything of a person is still readable, the crop did not match and the file must not be shared."""
import os
import sys

import cv2
import numpy as np

SIZE = (788, 491)
# areas that change from person to person (x0, y0, x1, y1), for the 788 x 491 reference
VARIABLE_AREAS = [(500, 118, 740, 456), (245, 118, 495, 250), (70, 246, 450, 352),
                  (400, 368, 448, 436), (532, 458, 718, 492), (0, 333, 72, 367)]
GROW = 10  # extra pixels around every area, so nothing is left at the edges

if len(sys.argv) < 2:
    sys.exit(__doc__)
img = cv2.imdecode(np.fromfile(sys.argv[1].strip('"'), dtype=np.uint8), cv2.IMREAD_COLOR)
if img is None:
    sys.exit("could not open the photo")

h, w = img.shape[:2]
if abs((w / h) / (SIZE[0] / SIZE[1]) - 1) > 0.06:
    sys.exit(f"the photo is {w}x{h}: crop it to the card only (width/height about {SIZE[0] / SIZE[1]:.2f}) and run again")
if (w, h) != SIZE:
    img = cv2.resize(img, SIZE, interpolation=cv2.INTER_AREA)

for (x0, y0, x1, y1) in VARIABLE_AREAS:
    mask = np.zeros(img.shape[:2], np.uint8)
    mask[max(0, y0 - GROW):y1 + GROW, max(0, x0 - GROW):x1 + GROW] = 255
    img = cv2.inpaint(img, mask, 5, cv2.INPAINT_TELEA)

os.makedirs("templates", exist_ok=True)
cv2.imwrite("templates/driving_license.png", img)
print("saved templates/driving_license.png")
print("NOW OPEN IT: no face, no name, no number may be readable. If something is, do not use or share the file.")