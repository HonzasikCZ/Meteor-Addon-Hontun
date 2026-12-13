from http.server import HTTPServer, SimpleHTTPRequestHandler
import urllib.request
import json
import os

os.chdir(os.path.dirname(os.path.abspath(__file__)))

class Handler(SimpleHTTPRequestHandler):
    def do_GET(self):
        if self.path.startswith('/api/uuid/'):
            name = self.path[10:]
            self.proxy(f'https://api.mojang.com/users/profiles/minecraft/{name}')
        elif self.path.startswith('/api/profile/'):
            uuid = self.path[13:]
            self.proxy(f'https://sessionserver.mojang.com/session/minecraft/profile/{uuid}?unsigned=false')
        else:
            super().do_GET()

    def proxy(self, url):
        try:
            req = urllib.request.Request(url, headers={'User-Agent': 'SkinLookup/1.0'})
            with urllib.request.urlopen(req, timeout=10) as r:
                data = r.read()
                self.send_response(r.status)
                self.send_header('Content-Type', 'application/json')
                self.end_headers()
                self.wfile.write(data)
        except urllib.error.HTTPError as e:
            self.send_response(e.code)
            self.send_header('Content-Type', 'application/json')
            self.end_headers()
            self.wfile.write(json.dumps({'error': str(e)}).encode())
        except Exception as e:
            self.send_response(500)
            self.send_header('Content-Type', 'application/json')
            self.end_headers()
            self.wfile.write(json.dumps({'error': str(e)}).encode())

    def log_message(self, format, *args):
        pass

print('Skin Lookup running at http://localhost:8090/skin-lookup.html')
HTTPServer(('localhost', 8090), Handler).serve_forever()
