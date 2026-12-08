# capture/src/main/python/blur_detector_laplacian.py
"""Live blur score for the finger: ridge-band energy / sensor-grain energy,
measured on the fingertip pad only. Also provides the finger box used by
DensenetBlurMethod's crop."""
import cv2
import numpy as np

_DEBUG_ENABLED = __debug__
def debug_print(message):
    if _DEBUG_ENABLED:
        print(message)

# Pixels at or above this are blown-out highlights: no ridge detail left, so they're not scored.
CLIP_THRESHOLD = 250

# The fingertip crop is resized to this width, so ridge spacing comes out about the
# same whatever the device resolution or finger distance.
FINGER_REFERENCE_WIDTH = 800

# Segmentation is ignored (whole frame scored) if the finger blob is smaller than this
# fraction of the frame, or wider than it is tall (an upright finger is always taller).
MIN_FINGER_AREA_FRACTION = 0.05
MIN_FINGER_ASPECT_RATIO = 1.0  # height / width

# Scored area: the fingertip pad, i.e. the top part of the finger box (the finger points
# up), stopping above the joint crease. Only pixels inside the finger outline count,
# with the outline shrunk so its edge and the background never count.
TIP_TOP_FRACTION = 0.05
TIP_BOTTOM_FRACTION = 0.55
MASK_ERODE_FRACTION = 0.08
MIN_SCORED_PX = 2000

# Scoring runs at half size (4x fewer pixels). At that size ridges are ~8-12 px apart:
# DoG(1.5, 3) keeps the ridge band, DoG(0.5, 1) keeps the finer sensor grain.
# Score = ridge energy / grain energy, so grainy frames don't pass on grain alone.
SCORE_DOWNSCALE = 0.5
RIDGE_SIGMA_FINE = 1.5
RIDGE_SIGMA_COARSE = 3.0
NOISE_SIGMA_FINE = 0.5
NOISE_SIGMA_COARSE = 1.0

# A fingertip darker than this is too dark to judge: score 0.
MIN_SCORE_BRIGHTNESS = 40.0

_ROTATE = {90: cv2.ROTATE_90_CLOCKWISE, 180: cv2.ROTATE_180, 270: cv2.ROTATE_90_COUNTERCLOCKWISE}


def _segment(gray):
    """Finger (x, y, w, h) box and filled mask of the largest dark blob (Otsu),
    or (None, None) if it isn't a plausible upright finger."""
    try:
        _, otsu_mask = cv2.threshold(gray, 0, 255, cv2.THRESH_BINARY_INV + cv2.THRESH_OTSU)
        contours, _ = cv2.findContours(otsu_mask, cv2.RETR_EXTERNAL, cv2.CHAIN_APPROX_SIMPLE)
        if not contours:
            return None, None
        largest = max(contours, key=cv2.contourArea)
        if cv2.contourArea(largest) / gray.size < MIN_FINGER_AREA_FRACTION:
            return None, None
        bbox = cv2.boundingRect(largest)
        _, _, bw, bh = bbox
        if bw <= 0 or (bh / bw) < MIN_FINGER_ASPECT_RATIO:
            return None, None
        mask = np.zeros_like(gray)
        cv2.drawContours(mask, [largest], -1, 255, thickness=cv2.FILLED)
        return bbox, mask
    except Exception:
        return None, None


def segment_finger(gray):
    """Finger box (x, y, w, h) or None."""
    return _segment(gray)[0]


def get_finger_bbox_from_rgba(rgba_bytes, width, height):
    """For DensenetBlurMethod: finger box [x, y, w, h] in the given (upright) ARGB_8888
    bitmap's coordinates, or [] if none. Returns a list, not None, because Kotlin checks
    the size (Chaquopy has no reliable None check)."""
    try:
        arr = np.frombuffer(rgba_bytes, dtype=np.uint8).reshape((height, width, 4))
        gray = cv2.cvtColor(arr[:, :, :3], cv2.COLOR_RGB2GRAY)  # copyPixelsToBuffer order is R,G,B,A
        bbox = segment_finger(gray)
        if bbox is None:
            return []
        x, y, w, h = bbox
        return [int(x), int(y), int(w), int(h)]
    except Exception as e:
        debug_print(f"[BlurLaplacian] get_finger_bbox_from_rgba failed: {e}")
        return []


def _upright(gray, rotation):
    """Rotates the raw sensor-orientation frame upright (the finger is sideways in the raw frame)."""
    code = _ROTATE.get(rotation % 360)
    return cv2.rotate(gray, code) if code is not None else gray


def _scored_region(gray):
    """Fingertip pad resized to FINGER_REFERENCE_WIDTH, plus the mask of pixels to score.
    Falls back to the whole frame if no finger is found. Returns (region, mask, label)."""
    bbox, finger_mask = _segment(gray)
    if bbox is None:
        region = gray
        mask = np.full(gray.shape, 255, np.uint8)
        label = "wholeFrame"
    else:
        x, y, bw, bh = bbox
        y0 = y + int(bh * TIP_TOP_FRACTION)
        y1 = y + int(bh * TIP_BOTTOM_FRACTION)
        region = gray[y0:y1, x:x + bw]
        mask = finger_mask[y0:y1, x:x + bw]
        label = "fingertip"

    rh, rw = region.shape
    if rw > 0 and rw != FINGER_REFERENCE_WIDTH:
        scale = FINGER_REFERENCE_WIDTH / rw
        size = (FINGER_REFERENCE_WIDTH, max(1, round(rh * scale)))
        interpolation = cv2.INTER_AREA if scale < 1.0 else cv2.INTER_LINEAR
        region = cv2.resize(region, size, interpolation=interpolation)
        mask = cv2.resize(mask, size, interpolation=cv2.INTER_NEAREST)

    if label == "fingertip":
        erode_px = max(1, int(FINGER_REFERENCE_WIDTH * MASK_ERODE_FRACTION))
        mask = cv2.erode(mask, np.ones((erode_px, erode_px), np.uint8))

    return region, mask, label


def _ridge_score(region, mask):
    """Ridge energy / grain energy over the masked, unclipped pixels. 0 if too few or too dark."""
    if min(region.shape) >= 4:
        region = cv2.resize(region, None, fx=SCORE_DOWNSCALE, fy=SCORE_DOWNSCALE, interpolation=cv2.INTER_AREA)
        mask = cv2.resize(mask, (region.shape[1], region.shape[0]), interpolation=cv2.INTER_NEAREST)
    region = region.astype(np.float32)

    scored = (mask > 0) & (region < CLIP_THRESHOLD)
    if int(np.count_nonzero(scored)) < MIN_SCORED_PX * SCORE_DOWNSCALE * SCORE_DOWNSCALE:
        return 0.0
    if float(region[scored].mean()) < MIN_SCORE_BRIGHTNESS:
        return 0.0

    blur = lambda s: cv2.GaussianBlur(region, (0, 0), s)
    ridge = blur(RIDGE_SIGMA_FINE) - blur(RIDGE_SIGMA_COARSE)
    grain = blur(NOISE_SIGMA_FINE) - blur(NOISE_SIGMA_COARSE)
    grain_energy = float(grain[scored].var())
    if grain_energy <= 0:
        return 0.0
    return float(ridge[scored].var()) / grain_energy


def main(nv21_bytes, width, height, rotation=0):
    """Called from LaplacianBlurMethod. Returns the ridge/grain score of the fingertip."""
    yuv = np.frombuffer(nv21_bytes, dtype=np.uint8).reshape((height * 3 // 2, width))
    gray = _upright(yuv[:height, :], rotation)  # NV21's Y plane is the grayscale image
    region, mask, label = _scored_region(gray)
    score = _ridge_score(region, mask)
    debug_print(f"[BlurLaplacian] region={label} score={score:.3f}")
    return score