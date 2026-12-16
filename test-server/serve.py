#!/usr/bin/env python3
"""
Serves SubsTrack backup test fixtures on port 8099.

Usage:  python3 serve.py [port]   (default port: 8099)

Files are served from the directory containing this script.
List them in a browser at http://localhost:8099/ or download directly,
e.g.:  curl -O http://localhost:8099/valid_full.json
"""

import http.server
import os
import sys

PORT = int(sys.argv[1]) if len(sys.argv) > 1 else 8099
HERE = os.path.dirname(os.path.abspath(__file__))


class Handler(http.server.SimpleHTTPRequestHandler):
    def __init__(self, *args, **kwargs):
        super().__init__(*args, directory=HERE, **kwargs)

    def end_headers(self):
        # Always fetch fresh fixtures (no caching during testing)
        self.send_header("Cache-Control", "no-store, must-revalidate")
        self.send_header("Pragma", "no-cache")
        super().end_headers()

    def guess_type(self, path):
        if str(path).endswith(".json"):
            return "application/json; charset=utf-8"
        return super().guess_type(path)


def main():
    with http.server.ThreadingHTTPServer(("", PORT), Handler) as httpd:
        print(f"Serving {HERE} on http://localhost:{PORT}/")
        print("Fixtures: valid_full.json, legacy.json, edge_cases.json,")
        print("          invalid_checksum.json, invalid_app.json,")
        print("          invalid_schema.json, invalid_json.json, empty.json")
        try:
            httpd.serve_forever()
        except KeyboardInterrupt:
            print("\nStopped.")


if __name__ == "__main__":
    main()