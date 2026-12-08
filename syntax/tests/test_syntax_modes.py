#!/usr/bin/env python3
"""Regression checks for the repository XMode syntax definitions.

Requires: lxml (pip install lxml)
Run from the repository root: python syntax/tests/test_syntax_modes.py
"""
from pathlib import Path
import re
import sys
from lxml import etree

SYNTAX_DIR = Path(__file__).resolve().parents[1]
MODES_DIR = SYNTAX_DIR / "modes"


def load_mode(name):
    return etree.parse(str(MODES_DIR / name))


def validate_all_modes():
    dtd = etree.DTD(str(SYNTAX_DIR / "xmode.dtd"))
    failures = []
    files = sorted(MODES_DIR.glob("*.xml"))
    for path in files:
        try:
            document = etree.parse(str(path))
            if not dtd.validate(document):
                failures.append(f"{path.name}: {dtd.error_log}")
        except (etree.XMLSyntaxError, OSError) as exc:
            failures.append(f"{path.name}: {exc}")
    if failures:
        raise AssertionError("Invalid XMode definitions:\n" + "\n".join(failures))
    return len(files)


def test_html_attributes():
    root = load_mode("html.xml")
    rules = root.find('.//RULES[@SET="TAGS"]')
    pattern = next(x.text for x in rules.findall("SEQ_REGEXP")
                   if x.get("TYPE") == "KEYWORD2" and "accept-charset" in (x.text or ""))
    matcher = re.compile(pattern, re.IGNORECASE)
    for source, expected in (
        ('class="card"', "class"), ('data-state="open"', "data-state"),
        ('aria-label="Close"', "aria-label"), ("disabled required", "disabled"),
        ('srcset="small.png 1x"', "srcset"), ('src="image.png"', "src"),
        ('popover="auto"', "popover"),
    ):
        match = matcher.search(source)
        assert match and match.group() == expected, source


def test_custom_element_boundary():
    root = load_mode("html.xml")
    rules = root.find('.//RULES[@SET="TAGS"]')
    pattern = next(x.text for x in rules.findall("SEQ_REGEXP") if x.get("TYPE") == "KEYWORD1")
    matcher = re.compile(pattern, re.IGNORECASE)
    assert matcher.search("my-widget ").group() == "my-widget"
    assert matcher.search("my-widget>").group() == "my-widget"
    assert matcher.search("data-state=") is None
    assert matcher.search("aria-label=") is None


def test_css_declarations_and_nesting():
    root = load_mode("css.xml")
    properties = root.find('.//RULES[@SET="PROPERTIES"]')
    declaration = properties.find("SPAN_REGEXP")
    matcher = re.compile(declaration.findtext("BEGIN"), re.IGNORECASE)
    for source in ("color: red;", "--theme-color: var(--surface);",
                   "background-color: rgb(10, 20, 30);",
                   "grid-template-columns: 1fr 1fr;"):
        assert matcher.search(source), source
    assert matcher.search(":hover {") is None
    nested = next(x for x in properties.findall("SPAN")
                  if x.findtext("BEGIN") == "{")
    assert nested.get("DELEGATE") == "PROPERTIES"
    global_rules = root.find('.//RULES[@SET="GLOBAL"]')
    at_pattern = next(x.text for x in global_rules.findall("SEQ_REGEXP")
                      if x.get("TYPE") == "KEYWORD1")
    at_matcher = re.compile(at_pattern)
    for rule in ("@media", "@container", "@scope", "@starting-style"):
        assert at_matcher.match(rule), rule
    main = root.find("RULES")
    assert any((x.text or "").strip() == "&" for x in main.findall("SEQ"))


def test_typescript_decorators():
    root = load_mode("typescript.xml")
    rules = root.find("RULES")
    pattern = next(x.text for x in rules.findall("SEQ_REGEXP")
                   if x.get("TYPE") == "KEYWORD4" and (x.text or "").startswith("@"))
    matcher = re.compile(pattern)
    for source, expected in (("@sealed", "@sealed"),
                             ("@controller.route", "@controller.route"),
                             ("@injectable()", "@injectable")):
        match = matcher.search(source)
        assert match and match.group() == expected, source


def test_jsx_tsx_props():
    for name in ("jsx.xml", "tsx.xml"):
        root = load_mode(name)
        rules = root.find('.//RULES[@SET="TAG"]')
        pattern = next(x.text for x in rules.findall("SEQ_REGEXP")
                       if x.get("TYPE") == "KEYWORD2")
        matcher = re.compile(pattern)
        for source, expected in (
            ('className="panel"', "className"), ("onClick={handler}", "onClick"),
            ('aria-label="Close"', "aria-label"), ('data-state="open"', "data-state"),
            ("disabled />", "disabled"),
        ):
            match = matcher.search(source)
            assert match and match.group() == expected, (name, source)
        assert any(x.tag == "SEQ" and (x.text or "").strip() == "..."
                   and x.get("TYPE") == "OPERATOR" for x in rules), name


def main():
    count = validate_all_modes()
    test_html_attributes()
    test_custom_element_boundary()
    test_css_declarations_and_nesting()
    test_typescript_decorators()
    test_jsx_tsx_props()
    print(f"PASS: {count} XMode files pass DTD validation")
    print("PASS: HTML attributes and custom-element boundaries")
    print("PASS: CSS declarations and nesting")
    print("PASS: TypeScript decorators")
    print("PASS: JSX/TSX props and spread syntax")
    print("NOTE: static grammar checks; rendered token colors require an editor/device test")


if __name__ == "__main__":
    try:
        main()
    except AssertionError as error:
        print(f"FAIL: {error}", file=sys.stderr)
        raise SystemExit(1)
