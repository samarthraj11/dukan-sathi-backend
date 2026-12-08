"""Settings for the scripts: environment variables first, then the .env file next to the project."""
import os
from pathlib import Path

_FILE = Path(__file__).resolve().parent.parent / ".env"


def setting(name, default=""):
    if os.environ.get(name):
        return os.environ[name]
    if _FILE.exists():
        for line in _FILE.read_text().splitlines():
            key, found, value = line.partition("=")
            if found and key.strip() == name and value:
                return value
    return default
