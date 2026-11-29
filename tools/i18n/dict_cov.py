import sys, os, json, re, subprocess
sys.path.insert(0,os.path.dirname(os.path.abspath(__file__)))
import extract
e=extract.collect()
tsv=open(os.path.join(extract.ROOT,'app/src/main/res/raw/i18n_en.tsv'),encoding='utf-8').read().split('\n')
have={(p[1],p[0]=='P') for p in (l.split('\t') for l in tsv if l.strip()) if len(p)==3}
missing=[(k,sorted(v)[0]) for k,v in e.items() if (k[0],k[1]) not in have and (k[0],False) not in have]
print('нет в словаре:',len(missing))
for (ru,pref),f in sorted(missing,key=lambda x:(x[1],x[0])): print(f'{f}|{ru}{" [P]" if pref else ""}')

# Baseline records existing extractor candidates, not an assertion of complete translations.
# Compare exact entries; a count-only threshold would allow new omissions to replace old ones.
if '--check' in sys.argv:
    from pathlib import Path
    baseline = set(Path(__file__).with_name('missing-baseline.txt').read_text(encoding='utf-8').splitlines())
    current = {f'{f}|{ru}{" [P]" if pref else ""}' for (ru, pref), f in missing}
    new = current - baseline
    resolved = baseline - current
    for entry in sorted(new):
        print(f'NEW: {entry}')
    for entry in sorted(resolved):
        print(f'REMOVE FROM BASELINE: {entry}')
    if new or resolved:
        sys.exit(1)
