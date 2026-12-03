"""Optional Xbox 360 output, created only when explicitly enabled."""
import math

BUTTONS = {
    "a": "A", "b": "B", "x": "X", "y": "Y", "lb": "LEFT_SHOULDER",
    "rb": "RIGHT_SHOULDER", "start": "START", "back": "BACK",
    "ls": "LEFT_THUMB", "rs": "RIGHT_THUMB", "up": "DPAD_UP",
    "down": "DPAD_DOWN", "left": "DPAD_LEFT", "right": "DPAD_RIGHT",
}


def update(pad, msg):
    import vgamepad as vg
    selected = msg["buttons"]
    if not isinstance(selected, list) or len(selected) > len(BUTTONS) or any(
            not isinstance(b, str) or b not in BUTTONS for b in selected):
        raise ValueError("Unknown controller buttons")
    axes = []
    for name in ("lx", "ly", "rx", "ry", "lt", "rt"):
        value = msg[name]
        minimum = 0 if name in ("lt", "rt") else -1
        if type(value) not in (float, int) or not minimum <= value <= 1 or not math.isfinite(value):
            raise ValueError("Invalid controller axis")
        axes.append(float(value))
    pad.reset()
    for button in selected:
        pad.press_button(getattr(vg.XUSB_BUTTON, "XUSB_GAMEPAD_" + BUTTONS[button]))
    lx, ly, rx, ry, lt, rt = axes
    pad.left_joystick_float(lx, ly)
    pad.right_joystick_float(rx, ry)
    pad.left_trigger_float(lt)
    pad.right_trigger_float(rt)
    pad.update()
