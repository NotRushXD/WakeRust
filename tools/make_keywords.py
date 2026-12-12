#!/usr/bin/env python3
"""Tokenise wake phrases with the KWS model's bpe.model (pure Python, no sentencepiece needed).

Usage: python3 tools/make_keywords.py <bpe.model> <tokens.txt> <out_dir>
Writes keywords_rust.txt / keywords_kite.txt / keywords_rio.txt (one line each, '@NAME' suffix).
"""
import struct, sys, os

def varint(b, i):
    r = s = 0
    while True:
        c = b[i]; i += 1
        r |= (c & 0x7F) << s
        if not c & 0x80: return r, i
        s += 7

def fields(b):
    i = 0
    while i < len(b):
        k, i = varint(b, i)
        f, w = k >> 3, k & 7
        if w == 0: v, i = varint(b, i)
        elif w == 1: v = b[i:i+8]; i += 8
        elif w == 2:
            n, i = varint(b, i); v = b[i:i+n]; i += n
        elif w == 5: v = b[i:i+4]; i += 4
        else: raise ValueError("bad wire type")
        yield f, w, v

def load(path):
    data = open(path, 'rb').read()
    pieces, model_type = {}, 1
    for f, w, v in fields(data):
        if f == 1:
            p, score, typ = None, 0.0, 1
            for ff, ww, vv in fields(v):
                if ff == 1: p = vv.decode('utf-8')
                elif ff == 2: score = struct.unpack('<f', vv)[0]
                elif ff == 3: typ = vv
            if typ == 1: pieces[p] = score   # NORMAL pieces only
        elif f == 2:
            for ff, ww, vv in fields(v):
                if ff == 3: model_type = vv
    return pieces, model_type

def encode_word(word, pieces, model_type):
    if model_type == 2:  # BPE: greedily merge the best-scoring adjacent pair
        syms = list(word)
        while True:
            best = None
            for i in range(len(syms) - 1):
                m = syms[i] + syms[i + 1]
                if m in pieces and (best is None or pieces[m] > best[0]):
                    best = (pieces[m], i)
            if best is None: return syms
            i = best[1]; syms[i:i + 2] = [syms[i] + syms[i + 1]]
    # UNIGRAM: Viterbi
    n = len(word); NEG = -1e18
    dp = [NEG] * (n + 1); back = [0] * (n + 1); dp[0] = 0
    for e in range(1, n + 1):
        for s in range(max(0, e - 16), e):
            p = word[s:e]
            if p in pieces and dp[s] + pieces[p] > dp[e]:
                dp[e] = dp[s] + pieces[p]; back[e] = s
    out, e = [], n
    while e > 0:
        out.append(word[back[e]:e]); e = back[e]
    return out[::-1]

def tokenize(phrase, pieces, model_type):
    toks = []
    for w in phrase.upper().split():
        toks += encode_word('▁' + w, pieces, model_type)
    return toks

# First phrase is the canonical one (its tag is reported); the rest are accent/pronunciation variants.
PHRASES = {
    'rust': ['HEY RUST', 'HE RUST', 'HEY RUS', 'HEY RAST'],
    'kite': ['HEY KITE', 'HEY KIT', 'HE KITE', 'HEY KEET'],
    'rio':  ['HEY RIO', 'HEY REO', 'HE RIO', 'HEY REEO'],
}

if __name__ == '__main__':
    bpe, tokens_txt, out = sys.argv[1:4]
    pieces, mt = load(bpe)
    vocab = {l.split()[0] for l in open(tokens_txt, encoding='utf-8') if l.strip()}
    os.makedirs(out, exist_ok=True)
    for name, phrases in PHRASES.items():
        lines = []
        for phrase in phrases:
            toks = tokenize(phrase, pieces, mt)
            bad = [t for t in toks if t not in vocab]
            if bad:
                print(f"skip '{phrase}': token(s) not in tokens.txt: {bad}")
                continue
            lines.append(' '.join(toks) + f' @{phrases[0].replace(" ", "_")}')
        open(os.path.join(out, f'keywords_{name}.txt'), 'w', encoding='utf-8').write('\n'.join(lines) + '\n')
        print(name, '->', *lines, sep='\n   ')
