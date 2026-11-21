"""Finds out whether a photo shows a known document layout, and aligns it to the reference."""
import cv2
import numpy as np

MAX_SIDE = 1000
RATIO = 0.75


class Template:
    def __init__(self, path, mask_rects=()):
        self.img = cv2.imread(path)
        if self.img is None:
            raise ValueError("cannot open " + path)
        self.h, self.w = self.img.shape[:2]
        gray = cv2.cvtColor(self.img, cv2.COLOR_BGR2GRAY)
        mask = np.full(gray.shape, 255, np.uint8)
        for (x0, y0, x1, y1) in mask_rects:   # variable areas are ignored: names, numbers, photo
            mask[y0:y1, x0:x1] = 0
        self.sift = cv2.SIFT_create(nfeatures=3000)
        self.kp, self.des = self.sift.detectAndCompute(gray, mask)


def _prep(img):
    h, w = img.shape[:2]
    s = min(1.0, MAX_SIDE / max(h, w))
    small = cv2.resize(img, None, fx=s, fy=s, interpolation=cv2.INTER_AREA) if s < 1 else img
    return small, s


def align(img, tpl):
    """Returns (inliers, H) where H maps template coordinates to the photo's coordinates,
    or (0, None) when the layout is not found."""
    small, s = _prep(img)
    gray = cv2.cvtColor(small, cv2.COLOR_BGR2GRAY)
    kp, des = tpl.sift.detectAndCompute(gray, None)
    if des is None or len(kp) < 8 or tpl.des is None:
        return 0, None
    matcher = cv2.BFMatcher(cv2.NORM_L2)
    good = []
    for pair in matcher.knnMatch(tpl.des, des, k=2):
        if len(pair) == 2 and pair[0].distance < RATIO * pair[1].distance:
            good.append(pair[0])
    if len(good) < 8:
        return len(good) // 4, None
    src = np.float32([tpl.kp[m.queryIdx].pt for m in good]).reshape(-1, 1, 2)
    dst = np.float32([kp[m.trainIdx].pt for m in good]).reshape(-1, 1, 2)
    H, inl = cv2.findHomography(src, dst, cv2.RANSAC, 5.0)
    if H is None:
        return 0, None
    inliers = int(inl.sum())
    # the outline of the template must land as a sane four-sided shape
    corners = np.float32([[0, 0], [tpl.w, 0], [tpl.w, tpl.h], [0, tpl.h]]).reshape(-1, 1, 2)
    quad = cv2.perspectiveTransform(corners, H).reshape(-1, 2)
    area = cv2.contourArea(quad.astype(np.float32))
    ratio = area / float(small.shape[0] * small.shape[1])
    if not cv2.isContourConvex(quad.astype(np.float32).reshape(-1, 1, 2)) or not (0.03 < ratio < 4.0):
        return 0, None
    S = np.diag([s, s, 1.0])               # back to the original photo resolution
    return inliers, np.linalg.inv(S) @ H