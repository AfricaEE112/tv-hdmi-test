#!/usr/bin/env python3
"""Підставний кінотеатр для перевірки застосунку: ті самі адреси й поля, що віддає справжній (apps/cinema у приватному
репозиторії hata), вигадані фільми й відео, намальовані ffmpeg. Справжній сервер сюди брати не можна: репозиторій закритий.

python3 kino.py [порт] [тека для відео]     GET /test/log — які запити й позначки були
"""
import hashlib
import http.server
import json
import os
import re
import shutil
import subprocess
import sys
import time
import urllib.parse

PORT = int(sys.argv[1]) if len(sys.argv) > 1 else 8810
DIR = sys.argv[2] if len(sys.argv) > 2 else '/tmp/kino'
V, LOG, PINGS, SEEN = 1700000000, [], [], {}
CUE = 'WEBVTT\n\n00:00.000 --> 02:00.000\nУкраїнські субтитри з файлу\n'


def ff(out, *a):
    p = os.path.join(DIR, out)
    if not os.path.isfile(p):
        subprocess.run(['ffmpeg', '-v', 'error', '-y', *a, p], check=True)
    return p


def clip(name, codec, audio):
    """12 секунд, повторені десять разів без перекодування: дві хвилини відео за кілька секунд роботи."""
    part = ff('part-' + name, '-f', 'lavfi', '-i', 'testsrc2=s=1280x720:r=24:d=12', '-f', 'lavfi', '-i', 'sine=d=12', *codec, '-pix_fmt', 'yuv420p', '-c:a', audio)
    return ff(name, '-stream_loop', '9', '-i', part, '-c', 'copy', '-movflags', '+faststart')


def picture(kind, key, size):
    h = hashlib.sha1(key.encode()).hexdigest()
    return ff('%s-%s.jpg' % (kind, key), '-f', 'lavfi', '-i', 'gradients=s=%s:c0=0x%s:c1=0x%s:x0=0:y0=0:x1=%s:y1=%s:d=1:seed=1' % (
        size, h[:6], h[6:12], *size.split('x')), '-frames:v', '1')


vid = lambda s: hashlib.sha1(s.encode()).hexdigest()[:16]
VID = {}                                       # id відео → {file, title, sub, next, of, vc, ac, w, h}


def add(name, title, sub, of, kind='h264'):
    f, vc, ac, w, h = {'h264': ('a.mp4', 'h264', 'aac', 1280, 720), 'hevc': ('hevc.mkv', 'hevc', 'aac', 1280, 720), 'ac3': ('ac3.mkv', 'h264', 'ac3', 1280, 720)}[kind]
    VID[vid(name)] = dict(id=vid(name), file=os.path.join(DIR, f), title=title, sub=sub, of=of, vc=vc, ac=ac, w=w, h=h, pos=0, at=0, dur=120.0, next=None)
    return vid(name)


def base(key, kind, title, orig, year, genres, rating, first, added):
    return dict(id=key, kind=kind, title=title, orig=orig, year=year, genres=genres, rating=rating, poster=V, back=0 if kind == 'anime' else V,
                added=V + added, thumb=[first, V], find=title + ' ' + orig)


FILMS, SHOWS, ANIME, TEXT = [], [], [], {}


def film(n, title, orig, year, genres, rating, kinds=('h264',), desc=''):
    key = 'f' + vid(title)[:11]
    ids = [add('%s-%d' % (title, i), title, str(year), key, k) for i, k in enumerate(kinds)]
    FILMS.append((base(key, 'film', title, orig, year, genres, rating, ids[0], n), ids))
    TEXT[key] = desc


def show(n, kind, title, orig, year, genres, rating, seasons, desc=''):
    key = ('s' if kind == 'show' else 'a') + vid(title)[:11]
    eps = [(s, e, 'Назва %d-%d' % (s, e) if kind == 'show' else '') for s, cnt in seasons for e in range(1, cnt + 1)]
    ids = [add('%s-%d-%d' % (title, s, e), title, ('Сезон %d, ' % s if kind == 'show' else '') + 'серія %d' % e + (' — ' + t if t else ''), key) for s, e, t in eps]
    for a, b in zip(ids, ids[1:]):
        VID[a]['next'] = b
    (SHOWS if kind == 'show' else ANIME).append((base(key, kind, title, orig, year, genres, rating, ids[0], n), list(zip(eps, ids))))
    TEXT[key] = desc


LONG = 'Доглядач маяка знаходить у шторм човен без людей, а в ньому карту місць, яких немає на жодній мапі. Щоб повернути зниклих, він вирушає слідом, і кожен острів питає в нього свою ціну.'
film(1, 'Тиха гавань', 'Quiet Harbour', 2024, ['драма', 'пригоди'], 8.2, ('h264', 'hevc'), LONG)
film(2, 'Останній потяг на Північ', 'The Last Train North', 2019, ['трилер'], 7.4, ('hevc',), 'Нічний потяг не зупиняється на станціях.')
film(3, 'Гучний зал', 'Loud Hall', 2021, ['комедія', 'музика'], 6.9, ('ac3',), 'Концерт, на якому все пішло не так.')
for i, t in enumerate(('Сонячний вітер', 'Дім над річкою', 'Сім листів', 'Зимовий сад', 'Поміж зірок і трав', 'Година сови')):
    film(4 + i, t, '', 2010 + i, ['драма' if i % 2 else 'фантастика'], 6 + i / 4, desc='Короткий опис фільму «%s».' % t)
show(20, 'show', 'Станція «Обрій»', 'Horizon Station', 2022, ['фантастика', 'драма'], 8.6, [(1, 6), (2, 4)], 'Екіпаж далекої станції прокидається й бачить, що Земля мовчить уже сорок років.')
show(19, 'show', 'Вулиця Паперова', 'Paper Street', 2018, ['комедія'], 7.7, [(1, 3)], 'Сусіди, які нічого не викидають.')
show(21, 'anime', 'Місто ліхтарів', 'Toro no Machi', 2023, ['Adventure', 'Fantasy'], 8.8, [(1, 5)], 'Дівчина розносить світло туди, де його забули.')


def prog(i):
    v = VID[i]
    done = bool(SEEN.get(i)) and v['pos'] < 5
    return {'pos': 0 if done else v['pos'], 'dur': v['dur'], 'done': done, 'at': v['at']}


def film_card(b, ids):
    p, i = max(((prog(i), i) for i in ids), key=lambda x: x[0]['at'])
    return dict(b, vid=i, res='720p', pos=p['pos'], dur=p['dur'], done=any(prog(x)['done'] for x in ids), at=p['at'])


def show_card(b, eps):
    ps = [(e, i, prog(i)) for e, i in eps]
    touched = [k for k, x in enumerate(ps) if x[2]['pos'] > 5 or x[2]['done']]
    nxt, at = None, 0
    if touched:
        k = max(touched, key=lambda k: ps[k][2]['at'])
        at = ps[k][2]['at']
        nxt = ps[k] if not ps[k][2]['done'] else next((x for x in ps[k + 1:] if not x[2]['done']), None)
    seen = sum(x[2]['done'] for x in ps)
    return dict(b, n=len(ps), seen=seen, seasons=len({e[0] for e, _ in eps}), at=at, start=eps[0][1], done=seen == len(ps),
                cont=nxt and dict(id=nxt[1], season=nxt[0][0] if b['kind'] == 'show' else None, ep=nxt[0][1], title=nxt[0][2], pos=nxt[2]['pos'], dur=nxt[2]['dur'], thumb=V))


def everything():
    return {'films': [film_card(*f) for f in FILMS], 'shows': [show_card(*s) for s in SHOWS], 'anime': [show_card(*s) for s in ANIME], 'busy': 0, 'ffmpeg': True,
            'admin': False, 'key': True, 'spriteN': 20, 'cfg': {'autoplay_next': True, 'next_delay': 8, 'resume': True}}


def title(key):
    more = {'desc': TEXT.get(key, ''), 'tagline': '', 'by': ['Олена Вигадана'], 'cast': [{'name': n, 'as': 'роль'} for n in ('Іван Уявний', 'Марта Придумана', 'Лев Нереальний')], 'found': True, 'hint': ''}
    for b, ids in FILMS:
        if b['id'] == key:
            return dict(film_card(b, ids), **more, runtime=118, tmdb=1, files=[dict(id=i, file='%s.%d.mkv' % (b['title'], n), size=4 << 30, w=1280, h=720, vc=VID[i]['vc'], ac=VID[i]['ac'], res='720p')
                                                                              for n, i in enumerate(ids)])
    for b, eps in SHOWS + ANIME:
        if b['id'] == key:
            s = b['kind'] == 'show'
            return dict(show_card(b, eps), **more, list=[{'n': n, 'name': 'Сезон %d' % n if s else 'Серії', 'eps': [
                dict(prog(i), id=i, n=e[1], title=e[2], desc='Про що серія %d сезону %d.' % (e[1], n) if s else '', date='', still='%dx%d' % (n, e[1]) if s else '', thumb=V, res='720p')
                for e, i in eps if e[0] == n]} for n in sorted({e[0] for e, _ in eps})])
    return None


def video(i):
    v = VID[i]
    return dict(id=i, title=v['title'], folder='Кінотеатр/' + v['sub'], ext='mkv', size=1 << 20, dur=v['dur'], w=v['w'], h=v['h'], thumb=V, sprite=0, pos=prog(i)['pos'], prep=False, ready=False,
                vc=v['vc'], ac=v['ac'], file=os.path.basename(v['file']))


class Handler(http.server.BaseHTTPRequestHandler):
    protocol_version = 'HTTP/1.1'

    def log_message(self, *a):
        pass

    def out(self, data, ctype='application/json', code=200):
        data = data if isinstance(data, bytes) else json.dumps(data, ensure_ascii=False).encode()
        self.send_response(code)
        self.send_header('Content-Type', ctype)
        self.send_header('Content-Length', str(len(data)))
        self.end_headers()
        self.wfile.write(data)

    def file(self, p, ctype):
        size, a, b = os.path.getsize(p), 0, os.path.getsize(p) - 1
        m = re.match(r'bytes=(\d+)-(\d*)', self.headers.get('Range') or '')
        if m:
            a, b = int(m.group(1)), min(int(m.group(2) or b), b)
        self.send_response(206 if m else 200)
        self.send_header('Content-Type', ctype)
        self.send_header('Accept-Ranges', 'bytes')
        self.send_header('Content-Length', str(b - a + 1))
        if m:
            self.send_header('Content-Range', 'bytes %d-%d/%d' % (a, b, size))
        self.end_headers()
        with open(p, 'rb') as f:
            f.seek(a)
            left = b - a + 1
            while left > 0:
                x = f.read(min(1 << 16, left))
                if not x:
                    break
                self.wfile.write(x)
                left -= len(x)

    def live(self, v, q):
        self.close_connection = True
        p = subprocess.Popen(['ffmpeg', '-v', 'error', '-ss', q.get('t', '0'), '-i', v['file'], '-vf', 'scale=-2:480', '-c:v', 'libx264', '-preset', 'ultrafast', '-g', '48', '-c:a', 'aac', '-ac', '2',
                              '-f', 'mp4', '-movflags', 'frag_keyframe+empty_moov+default_base_moof', 'pipe:1'], stdout=subprocess.PIPE)
        self.send_response(200)
        self.send_header('Content-Type', 'video/mp4')
        self.send_header('Connection', 'close')
        self.end_headers()
        try:
            shutil.copyfileobj(p.stdout, self.wfile)
        finally:
            p.kill()

    def do_GET(self):
        u = urllib.parse.urlsplit(self.path)
        q, path = dict(urllib.parse.parse_qsl(u.query)), u.path
        if path == '/test/log':
            return self.out({'requests': LOG, 'pings': PINGS, 'seen': SEEN})
        LOG.append(self.path)
        try:
            return self.answer(path, q)
        except ConnectionError:
            self.close_connection = True

    def answer(self, path, q):
        _, a, *rest = path.split('/')
        if path == '/api/hello':
            return self.out({'app': 'kino', 'host': 'hata', 'port': PORT})
        if path == '/api/all':
            return self.out(everything())
        x = rest[-1].split('.')[0] if rest else ''
        if path.startswith('/api/title/') and title(x):
            return self.out(title(x))
        i = rest[1] if a == 'api' and len(rest) > 1 else rest[0] if rest else ''
        if i in VID:
            v = VID[i]
            if path.startswith('/api/play/'):
                return self.out({'v': video(i), 'next': video(v['next']) if v['next'] else None, 'of': v['of']})
            if path.startswith('/api/subs/'):
                return self.out({'subs': [{'n': 0, 'lang': 'uk', 'label': 'Українські', 'def': True, 'forced': False, 'ai': False, 'ext': True}], 'ai': None, 'aiReady': False})
            if a == 'subs':
                return self.out(CUE.encode(), 'text/vtt; charset=utf-8')
            if a == 'thumb':
                return self.file(picture('thumb', i, '640x360'), 'image/jpeg')
            if a == 'stream':
                return self.file(v['file'], 'video/mp4' if v['file'].endswith('mp4') else 'video/x-matroska')
            if a == 'live':
                return self.live(v, q)
        if a == 'poster' or path.startswith('/anime/cover/'):
            return self.file(picture('poster', x, '500x750'), 'image/jpeg')
        if a in ('back', 'still'):
            return self.file(picture(a, '-'.join(rest), '1280x720' if a == 'back' else '300x168'), 'image/jpeg')
        return self.out({'error': 'not found'}, code=404)

    def do_POST(self):
        d = json.loads(self.rfile.read(int(self.headers.get('Content-Length') or 0)) or b'{}')
        LOG.append('POST ' + self.path)
        if self.path == '/api/ping':
            PINGS.append(d)
            v = VID[d['id']]
            end = d.get('ended') or d['pos'] >= v['dur'] * 0.9
            v['pos'], v['at'] = 0 if end else d['pos'], time.time()
            if end:
                SEEN[d['id']] = 1
            return self.out({'ok': True})
        if self.path == '/api/seen':
            for i in d['ids']:
                SEEN[i], VID[i]['pos'], VID[i]['at'] = int(bool(d['seen'])), 0, time.time()
            return self.out({'ok': True})
        return self.out({'error': 'not found'}, code=404)


if __name__ == '__main__':
    os.makedirs(DIR, exist_ok=True)
    x264 = ('-c:v', 'libx264', '-preset', 'ultrafast', '-g', '48')
    clip('a.mp4', x264, 'aac')
    clip('ac3.mkv', x264, 'ac3')
    clip('hevc.mkv', ('-c:v', 'libx265', '-preset', 'ultrafast', '-x265-params', 'log-level=error'), 'aac')
    print('Підставний кінотеатр: http://127.0.0.1:%d' % PORT, flush=True)
    http.server.ThreadingHTTPServer(('0.0.0.0', PORT), Handler).serve_forever()
