import os
import re
import sys

HOLEHE_MODULES_DIR = r"D:\holehe\holehe\modules"
PYTHON_MODULES_DIR = os.path.join(os.path.dirname(os.path.dirname(__file__)), "holehe_engine", "modules")
KOTLIN_DIR = os.path.join(
    os.path.dirname(os.path.dirname(__file__)),
    "android-app", "app", "src", "main", "java", "com", "socialosint", "tool",
)


def main() -> int:
    expected: list[tuple[str, str]] = []
    for cat in sorted(os.listdir(HOLEHE_MODULES_DIR)):
        cdir = os.path.join(HOLEHE_MODULES_DIR, cat)
        if not os.path.isdir(cdir) or cat == "__pycache__":
            continue
        for fn in sorted(os.listdir(cdir)):
            if fn.endswith(".py") and fn != "__init__.py":
                expected.append((cat, fn[:-3]))

    py_missing = []
    for cat, name in expected:
        target = os.path.join(PYTHON_MODULES_DIR, cat, f"{name}.py")
        if not os.path.isfile(target):
            py_missing.append(f"{cat}/{name}")

    kt_names: set[str] = set()
    kt_pattern_1 = re.compile(r'HoleheModule\(\s*"([^"]+)"')
    kt_pattern_2 = re.compile(r'mybbForumModule\(\s*"([^"]+)"')
    for fn in os.listdir(KOTLIN_DIR):
        if fn.startswith("HoleheModules_") and fn.endswith(".kt"):
            with open(os.path.join(KOTLIN_DIR, fn), "r", encoding="utf-8") as f:
                src = f.read()
            kt_names.update(m.lower() for m in kt_pattern_1.findall(src))
            kt_names.update(m.lower() for m in kt_pattern_2.findall(src))

    kt_missing = [f"{cat}/{name}" for cat, name in expected if name.lower() not in kt_names]

    py_count = len(expected) - len(py_missing)
    kt_count = len(expected) - len(kt_missing)
    print(f"{py_count}/{len(expected)} Python, {kt_count}/{len(expected)} Kotlin")

    if py_missing:
        print("Missing Python:", py_missing)
    if kt_missing:
        print("Missing Kotlin:", kt_missing)

    return 0 if (not py_missing and not kt_missing) else 1


if __name__ == "__main__":
    sys.exit(main())
