#!/usr/bin/env python3
"""Runner-local synthetic HTTP responder; listens on host loopback only."""
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path
import re
class Handler(BaseHTTPRequestHandler):
    def do_HEAD(self):
        self.send_response(204)
        self.end_headers()
    def do_GET(self):
        if not re.fullmatch(r"/qa/[a-z]+", self.path):
            self.send_error(404)
            return
        with Path("signed-qa/http-events.txt").open("a") as f:
            f.write(self.path+"\n")
        data=("QA-VITRUM-"+self.path.rsplit("/",1)[1]).encode()
        self.send_response(200)
        self.send_header("Content-Length",str(len(data)))
        self.end_headers()
        self.wfile.write(data)
ThreadingHTTPServer(("127.0.0.1",19092),Handler).serve_forever()
