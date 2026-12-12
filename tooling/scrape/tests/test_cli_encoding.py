"""The coverage report crashed a multi-hour pilot run on Windows: a unicode
checkmark hit the console's default cp1252 encoding at the very last step.
cli.py now forces UTF-8 on import. Verified via a subprocess (not an import
in-process) so this test doesn't mutate the test runner's own stdout.
"""
import subprocess
import sys


def test_importing_cli_forces_utf8_stdout():
    result = subprocess.run(
        [sys.executable, "-c", "import scrape.cli, sys; print(sys.stdout.encoding)"],
        capture_output=True, text=True, check=True,
    )
    assert result.stdout.strip().lower() == "utf-8"


def test_cli_can_print_non_ascii_without_crashing():
    code = "import scrape.cli; print(chr(0xFC) + chr(0x2713))"
    result = subprocess.run(
        [sys.executable, "-c", code],
        capture_output=True, text=True,
    )
    assert result.returncode == 0, f"stderr: {result.stderr}"
    assert "UnicodeEncodeError" not in result.stderr
