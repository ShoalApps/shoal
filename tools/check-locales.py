"""Validate bundled UI translations without Android or network access."""
from pathlib import Path
import json,re,xml.etree.ElementTree as ET
root=Path(__file__).resolve().parents[1]/'app/src/main'
catalogues=root/'assets/i18n';english=json.loads((catalogues/'en.json').read_text(encoding='utf-8'));tags=json.loads((catalogues/'languages.json').read_text(encoding='utf-8'))
assert tags[0]=='en-GB' and len(tags)==len(set(tags))
placeholders=lambda text:sorted(re.findall(r'\{[0-9]+\}',text))
# What automatic translation gives back when it is lost: one word, again and again.
noise=re.compile(r'(?i)(?<!\w)(\w{2,})(?:\W+\1(?!\w)){2,}')
for tag in tags:
    assert re.fullmatch(r'[a-z]{2,3}(?:-[A-Za-z0-9]{2,8})*',tag),tag
    if tag=='en-GB':continue
    table=json.loads((catalogues/f'{tag}.json').read_text(encoding='utf-8'))
    for source,target in table.items():
        assert source in english,(tag,source)
        assert placeholders(source)==placeholders(target),(tag,source,'unsafe placeholders')
        assert target.strip(),(tag,source,'empty translation')
        assert not noise.search(target) or noise.search(source),(tag,source,'the same word over and over')
        assert re.search(r'\w',target) or not re.search(r'\w',source),(tag,source,'no words')
        for marker in ('▁','⁇','<unk>'):
            assert marker in source or marker not in target,(tag,source,'leaked translation tokens')
config=ET.parse(root/'res/xml/locales_config.xml').getroot();ns='{http://schemas.android.com/apk/res/android}'
assert {n.attrib[ns+'name'] for n in config}==set(tags)
print(f'{len(tags)} language choices; {len(english)} UI phrases; all placeholders and locale declarations valid.')
