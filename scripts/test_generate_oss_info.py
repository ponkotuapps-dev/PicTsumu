import importlib.util
import json
import os
from pathlib import Path
import tempfile
import threading
import time
import unittest
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer

spec = importlib.util.spec_from_file_location("oss_info", Path(__file__).with_name("generate-oss-info.py"))
oss = importlib.util.module_from_spec(spec)
spec.loader.exec_module(oss)


class MetadataTest(unittest.TestCase):
    def test_gradle_modules(self):
        report = "sample:library:2.0\nsample:other:3.0\nsample:library:2.0"
        self.assertEqual(oss.dependencies(report), {("sample", "library", "2.0"), ("sample", "other", "3.0")})
        for invalid in ("", "sample:library", "sample:library:"):
            with self.assertRaises(ValueError):
                oss.dependencies(invalid)

    def test_offline_cache_miss(self):
        with tempfile.TemporaryDirectory() as directory:
            with self.assertRaisesRegex(RuntimeError, "offline"):
                oss.PomReader(Path(directory), offline=True).model(("test", "child", "1"))

    def test_pom_inheritance_and_cache_expiry(self):
        requests = []
        parent = b"""<project><groupId>test</groupId><artifactId>parent</artifactId><version>1</version><licenses><license><name>License A</name><url>https://example.org/license</url></license></licenses></project>"""
        child = b"""<project><parent><groupId>test</groupId><artifactId>parent</artifactId><version>1</version></parent><artifactId>child</artifactId><name>${project.artifactId}</name></project>"""
        class Handler(BaseHTTPRequestHandler):
            def do_GET(self):
                requests.append(self.path)
                body = parent if self.path.endswith("parent-1.pom") else child
                self.send_response(200)
                self.end_headers()
                self.wfile.write(body)
            def log_message(self, *args):
                pass
        server = ThreadingHTTPServer(("127.0.0.1", 0), Handler)
        thread = threading.Thread(target=server.serve_forever, daemon=True)
        thread.start()
        try:
            with tempfile.TemporaryDirectory() as directory:
                repo = f"http://127.0.0.1:{server.server_port}/"
                cache = Path(directory)
                model = oss.PomReader(cache, (repo,)).model(("test", "child", "1"))
                self.assertEqual(model["name"], "child")
                self.assertEqual(model["licenses"][0]["name"], "License A")
                self.assertEqual(len(requests), 2)
                oss.PomReader(cache, (repo,)).model(("test", "child", "1"))
                self.assertEqual(len(requests), 2)
                for f in cache.iterdir():
                    os.utime(f, (time.time() - 3601, time.time() - 3601))
                oss.PomReader(cache, (repo,), offline=True).model(("test", "child", "1"))
                self.assertEqual(len(requests), 2)
                oss.PomReader(cache, (repo,)).model(("test", "child", "1"))
                self.assertEqual(len(requests), 4)
        finally:
            server.shutdown()
            server.server_close()
            thread.join()


if __name__ == "__main__":
    unittest.main()
