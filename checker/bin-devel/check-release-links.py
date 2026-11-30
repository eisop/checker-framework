#!/usr/bin/env python3
"""Checks the links of the HTML pages that the Checker Framework release zip ships.

Usage: check-release-links.py [--online] UNPACKED_ZIP_DIR

UNPACKED_ZIP_DIR is the checker-framework-VERSION directory that results from unpacking the
release zip.  The pages checked are docs/checker-framework-webpage.html,
docs/checker-framework-quick-start.html, and the manual, docs/manual/manual.html.  See the comment
at the top of the first one for why its links are a mixture of relative and absolute.

Offline checks (always run; no network):
 * a relative link must name a file or directory that the zip contains, or, for a link into the
   Javadoc, an entry of checker/dist/checker-javadoc.jar; a fragment must name an anchor of that
   file;
 * an absolute path must be one of the site singletons below, and the zip download must be this
   release's;
 * an external (http/https) link must be well-formed.
With --online, each external link of the web page and the quick-start guide is also fetched.  That
is flaky, so it is not for pull requests; the release build uses it.  The manual's several hundred
external links are not fetched.
"""

import argparse
import http.client
import re
import sys
import time
import urllib.error
import urllib.request
import zipfile
from html.parser import HTMLParser
from pathlib import Path
from urllib.parse import unquote, urldefrag, urlparse

# The pages to check, mapped to whether their external links are fetched with --online.
PAGES = {
    "docs/checker-framework-webpage.html": True,
    "docs/checker-framework-quick-start.html": True,
    "docs/manual/manual.html": False,
}

# Relative targets that the website generator produces rather than the zip carrying them, mapped
# to the zip file the generator produces them from.  A link to the key resolves on the website.
GENERATED = {
    "quick-start.html": "docs/checker-framework-quick-start.html",
    "CFLogo.png": "docs/tutorial/CFLogo.png",
}

# The web page links to the Javadoc as api/ and the manual as ../api/, a directory that the zip
# carries as a jar.  The website generator unpacks the jar there.  A link into it is checked
# against the jar's entries.
JAVADOC_DIR = "docs/api/"
JAVADOC_JAR = "checker/dist/checker-javadoc.jar"

# Absolute paths: site singletons, which exist only on the website, not in the zip.
SITE_SINGLETONS = {
    "/cf/releases/releases.html",
    "/cf/dev/",
    "/afu/annotation-file-utilities.html",
}


class LinkParser(HTMLParser):
    """Collects the link targets and the anchors of a page."""

    def __init__(self) -> None:
        """Create an empty parser."""
        super().__init__()
        self.links: list[str] = []
        self.anchors: set[str] = set()

    def handle_starttag(self, tag, attrs):
        """Record the links and anchors of a start tag."""
        for name, value in attrs:
            if value is None:
                continue
            if name in ("href", "src") and tag in ("a", "link", "img", "script", "area"):
                self.links.append(value)
            elif name == "id" or (name == "name" and tag == "a"):
                self.anchors.add(value)


def parse(text: str) -> LinkParser:
    """Parse the given HTML text.

    Returns:
        the links and anchors of the text
    """
    parser = LinkParser()
    parser.feed(text)
    return parser


def check_external(url: str, online: bool, errors: list[str], where: str) -> None:
    """Check the syntax of an external link and, if online, fetch it."""
    parts = urlparse(url)
    # A backslash or brace is a LaTeX macro that was not expanded, such as one inside \url.
    if not parts.netloc or any(c in url for c in " \\{}"):
        errors.append(f"{where}: malformed URL {url}")
        return
    if not online:
        return
    request_url = urldefrag(url)[0]
    last = None
    # A site that is down for a moment would otherwise fail the release build, so each link is
    # tried three times, a little apart.  A permanent error, such as 404 Not Found, is not retried:
    # the link is genuinely broken, and retrying only wastes the release build's time.
    retry = True
    for attempt in range(3):
        if attempt:
            if not retry:
                break
            time.sleep(10 * attempt)
        for method in ("HEAD", "GET"):
            req = urllib.request.Request(
                request_url,
                method=method,
                headers={"User-Agent": "Mozilla/5.0 check-release-links"},
            )
            try:
                with urllib.request.urlopen(req, timeout=30):
                    return
            except urllib.error.HTTPError as e:
                last = f"HTTP {e.code}"
                # A 4xx client error other than 429 Too Many Requests will not change on a retry.
                # A HEAD that is rejected (e.g. 405) may still work as a GET, so only the GET
                # result decides whether to retry.
                if method == "GET":
                    retry = e.code >= 500 or e.code == 429
            except (OSError, http.client.HTTPException) as e:
                # A network error, or a malformed response such as a bad status line.
                last = f"{type(e).__name__}: {e}"
                retry = True
    errors.append(f"{where}: cannot fetch {url}: {last}")


def main() -> int:
    """Check the links of the pages that the release zip ships.

    Returns:
        the exit code: 0 if all links are valid
    """
    ap = argparse.ArgumentParser(description=__doc__.split("\n")[0])
    ap.add_argument("--online", action="store_true", help="also fetch the external links")
    ap.add_argument("root", type=Path, help="the unpacked checker-framework-VERSION directory")
    args = ap.parse_args()
    root: Path = args.root.resolve()
    version = root.name.removeprefix("checker-framework-")
    zip_link = f"/cf/checker-framework-{version}.zip"
    errors: list[str] = []
    parsed: dict[Path, LinkParser] = {}
    javadoc_jar_path = root / JAVADOC_JAR
    if not javadoc_jar_path.is_file():
        print(f"check-release-links: {JAVADOC_JAR}: not in the release", file=sys.stderr)
        return 1
    javadoc = zipfile.ZipFile(javadoc_jar_path)
    javadoc_entries = set(javadoc.namelist())
    javadoc_parsed: dict[str, LinkParser] = {}

    def anchors_of(path: Path) -> set[str]:
        if path not in parsed:
            parsed[path] = parse(path.read_text(encoding="utf-8", errors="replace"))
        return parsed[path].anchors

    def javadoc_anchors_of(entry: str) -> set[str]:
        if entry not in javadoc_parsed:
            javadoc_parsed[entry] = parse(javadoc.read(entry).decode("utf-8", errors="replace"))
        return javadoc_parsed[entry].anchors

    for page, fetch in PAGES.items():
        page_path = root / page
        if not page_path.is_file():
            errors.append(f"{page}: not in the release")
            continue
        anchors_of(page_path)
        links = parsed[page_path].links
        if not links:
            errors.append(f"{page}: no links found; is the page parsed correctly?")
        for link in links:
            where = f"{page}: {link}"
            if re.match(r"(mailto|javascript):", link):
                continue
            if re.match(r"https?://", link):
                check_external(link, args.online and fetch, errors, page)
                continue
            if re.match(r"[a-z][a-z0-9+.-]*:", link, re.IGNORECASE) or link.startswith("//"):
                errors.append(f"{where}: unexpected URL scheme")
                continue
            target, fragment = urldefrag(link)
            target = unquote(target)
            fragment = unquote(fragment)
            if target.startswith("/"):
                if target in SITE_SINGLETONS or target == zip_link:
                    continue
                if re.fullmatch(r"/cf/checker-framework-.*\.zip", target):
                    errors.append(f"{where}: this release is {version}, so expected {zip_link}")
                else:
                    errors.append(f"{where}: absolute path that is not a known site singleton")
                continue
            if target == "":
                resolved = page_path
            elif target in GENERATED:
                resolved = root / GENERATED[target]
            else:
                resolved = (page_path.parent / target).resolve()
                if root not in resolved.parents and resolved != root:
                    errors.append(f"{where}: points outside the release")
                    continue
                relative = resolved.relative_to(root).as_posix()
                if target.endswith("/"):
                    relative += "/"
                if relative.startswith(JAVADOC_DIR):
                    entry = relative.removeprefix(JAVADOC_DIR)
                    if entry == "" or entry.endswith("/"):
                        entry += "index.html"
                    if entry not in javadoc_entries:
                        errors.append(f"{where}: {entry} is not in {JAVADOC_JAR}")
                    elif fragment and fragment not in javadoc_anchors_of(entry):
                        errors.append(f"{where}: no anchor '{fragment}' in {JAVADOC_JAR}:{entry}")
                    continue
                if target.endswith("/"):
                    resolved = resolved / "index.html"
            if not resolved.is_file():
                errors.append(f"{where}: {resolved.relative_to(root)} is not in the release")
                continue
            if fragment and resolved.suffix == ".html":
                if fragment not in anchors_of(resolved):
                    errors.append(
                        f"{where}: no anchor '{fragment}' in {resolved.relative_to(root)}"
                    )

    javadoc.close()
    for e in errors:
        print(f"check-release-links: {e}", file=sys.stderr)
    if errors:
        print(f"check-release-links: {len(errors)} problem(s).", file=sys.stderr)
        return 1
    print("check-release-links: all links OK.")
    return 0


if __name__ == "__main__":
    sys.exit(main())
