"""Serves LiftLog builds to the phone. Usage: update_server.py HOST PORT DIR

Bound to the PC's Tailscale address only, so nothing on the home network or internet can reach it.
"""
import functools
import http.server
import sys

host, port, root = sys.argv[1], int(sys.argv[2]), sys.argv[3]


class Handler(http.server.SimpleHTTPRequestHandler):
    extensions_map = {**http.server.SimpleHTTPRequestHandler.extensions_map,
                      '.apk': 'application/vnd.android.package-archive',
                      '.json': 'application/json'}

    def end_headers(self):
        self.send_header('Cache-Control', 'no-store')
        super().end_headers()


http.server.ThreadingHTTPServer((host, port), functools.partial(Handler, directory=root)).serve_forever()
