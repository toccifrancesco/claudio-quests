#!/usr/bin/env python3
"""A pretend Dropbox, for tests: the few calls Claudio makes, as strict as the real one. Nothing leaves the PC.

    fake_dropbox.py PORT [DIR]     (0 = any free port; it says which)

GET /test/WHAT changes its mood: expire (every pass given so far is refused), revoke (the permission too), full, scope (a permission not ticked), busy (the next
two calls), offline / online, slow / fast. GET /test/files lists what it holds.
"""
import base64, hashlib, http.server, json, os, sys, time, urllib.parse, secrets

files, tokens, codes, permissions = {}, set(), {}, set()   # path -> (bytes, rev, at)
mood = {'busy': 0, 'full': False, 'offline': False, 'slow': False, 'scope': False}
DIR = sys.argv[2] if len(sys.argv) > 2 else None
KEY = 'your-dropbox-app-key'
revs = [0x5f0000000]

def content_hash(b):
    return hashlib.sha256(b''.join(hashlib.sha256(b[i:i + 4194304]).digest() for i in range(0, len(b), 4194304))).hexdigest()

def meta(path):
    b, rev, at = files[path]
    return {'name': path.rsplit('/', 1)[1], 'path_lower': path.lower(), 'path_display': path, 'id': 'id:' + rev, 'rev': rev, 'size': len(b),
            'server_modified': time.strftime('%Y-%m-%dT%H:%M:%SZ', time.gmtime(at)), 'client_modified': time.strftime('%Y-%m-%dT%H:%M:%SZ', time.gmtime(at)),
            'content_hash': content_hash(b), 'is_downloadable': True}

class H(http.server.BaseHTTPRequestHandler):
    protocol_version = 'HTTP/1.1'
    def log_message(self, f, *a): print(f % a, file=sys.stderr, flush=True)
    def say(self, status, body, head=(), kind='application/json'):
        if isinstance(body, (dict, list)): body = json.dumps(body).encode()
        elif isinstance(body, str): body = body.encode()
        self.send_response(status)
        for k, v in head: self.send_header(k, v)
        self.send_header('Content-Type', kind); self.send_header('Content-Length', str(len(body))); self.end_headers(); self.wfile.write(body)
    def wrong(self, summary): self.say(409, {'error_summary': summary + '/..', 'error': {'.tag': summary.split('/')[0]}})

    def do_GET(self):
        u = urllib.parse.urlparse(self.path); q = dict(urllib.parse.parse_qsl(u.query))
        if u.path.startswith('/test/'):
            w = u.path[6:]
            if w == 'files': return self.say(200, {p: len(v[0]) for p, v in files.items()})
            if w == 'expire': tokens.clear()
            elif w == 'revoke': tokens.clear(); permissions.clear()
            elif w in ('full', 'scope'): mood[w] = not mood[w]
            elif w == 'busy': mood['busy'] = 2
            elif w in ('offline', 'online'): mood['offline'] = w == 'offline'
            elif w in ('slow', 'fast'): mood['slow'] = w == 'slow'
            elif w == 'wipe': files.clear()
            elif w.startswith('delete'): files.pop(q['path'], None)
            return self.say(200, mood)
        if u.path == '/oauth2/authorize':
            if q.get('client_id') != KEY or q.get('response_type') != 'code' or q.get('code_challenge_method') != 'S256' or len(q.get('code_challenge', '')) != 43 or 'redirect_uri' in q:
                return self.say(400, 'bad request: ' + str(q), kind='text/plain')
            code = 'FAKE' + secrets.token_hex(12); codes[code] = (q['code_challenge'], q.get('token_access_type') == 'offline')
            return self.say(200, f'<h1>Pretend Dropbox</h1><p>Access code:</p><h2><input value="{code}" size=40></h2>', kind='text/html')
        self.say(404, 'no', kind='text/plain')

    def do_POST(self):
        n = self.headers.get('Content-Length')
        if n is None: return self.say(411, 'no length', kind='text/plain')
        body = self.rfile.read(int(n))
        if len(body) != int(n): return
        if mood['offline']: self.close_connection = True; return self.connection.close()
        if mood['slow']: time.sleep(3)
        kind = self.headers.get('Content-Type', '')
        if self.path == '/oauth2/token':
            f = dict(urllib.parse.parse_qsl(body.decode()))
            bad = lambda: self.say(400, {'error': 'invalid_grant', 'error_description': "code doesn't exist or has expired"})
            if f.get('client_id') != KEY or 'client_secret' in f: return self.say(400, {'error': 'invalid_client'})
            out = {'token_type': 'bearer', 'expires_in': 14400, 'account_id': 'dbid:x'}
            if f['grant_type'] == 'authorization_code':
                c = codes.pop(f['code'], None)
                v = base64.urlsafe_b64encode(hashlib.sha256(f.get('code_verifier', '').encode()).digest()).decode().rstrip('=')
                if not c or c[0] != v: return bad()
                if c[1]: out['refresh_token'] = secrets.token_hex(16); permissions.add(out['refresh_token'])
            elif f['refresh_token'] not in permissions: return bad()
            out['access_token'] = 'sl.' + secrets.token_hex(20); tokens.add(out['access_token'])
            return self.say(200, out)
        t = self.headers.get('Authorization', '').removeprefix('Bearer ')
        if t not in tokens: return self.say(401, {'error_summary': 'invalid_access_token/', 'error': {'.tag': 'invalid_access_token'}})
        if mood['scope']: return self.say(401, {'error_summary': 'missing_scope/', 'error': {'.tag': 'missing_scope', 'required_scope': 'files.content.write'}})
        if mood['busy']: mood['busy'] -= 1; return self.say(429, {'error_summary': 'too_many_requests/'}, [('Retry-After', '1')])
        if self.path == '/2/auth/token/revoke': tokens.discard(t); permissions.clear(); return self.say(200, 'null')
        up = self.path in ('/2/files/upload', '/2/files/download')
        if kind != ('application/octet-stream' if up else 'application/json'): return self.say(400, 'Bad HTTP "Content-Type" header: ' + kind, kind='text/plain')
        a = json.loads(self.headers['Dropbox-API-Arg'] if up else body)
        p = a.get('path', '')
        if p and not p.startswith('/'): return self.say(400, 'bad path', kind='text/plain')
        if self.path == '/2/files/download':
            if p not in files: return self.wrong('path/not_found')
            return self.say(200, files[p][0], [('Dropbox-API-Result', json.dumps(meta(p)))], 'application/octet-stream')
        if self.path == '/2/files/upload':
            if mood['full']: return self.wrong('path/insufficient_space')
            m = a['mode']; want = m['update'] if isinstance(m, dict) else None
            if (files[p][1] if p in files else None) != want: return self.wrong('path/conflict/file')
            revs[0] += 1; files[p] = (body, '%x' % revs[0], time.time())
            if DIR:
                d = DIR + p; os.makedirs(os.path.dirname(d), exist_ok=True); open(d, 'wb').write(body)
            return self.say(200, meta(p))
        if self.path in ('/2/files/list_folder', '/2/files/list_folder/continue'):
            # Three at a time, so the pages get used.
            folder, at = (p, 0) if 'cursor' not in a else (a['cursor'].split('|')[0], int(a['cursor'].split('|')[1]))
            here = sorted(f for f in files if f.startswith(folder + '/'))
            if not here: return self.wrong('path/not_found')
            return self.say(200, {'entries': [{'.tag': 'file', **meta(f)} for f in here[at:at + 3]], 'cursor': f'{folder}|{at + 3}', 'has_more': len(here) > at + 3})
        if self.path == '/2/files/delete_v2':
            if p not in files: return self.wrong('path_lookup/not_found')
            m = meta(p); del files[p]; return self.say(200, {'metadata': {'.tag': 'file', **m}})
        self.say(404, 'no such call', kind='text/plain')

s = http.server.ThreadingHTTPServer(('127.0.0.1', int(sys.argv[1])), H)
print('port', s.server_port, flush=True)
s.serve_forever()
