#!/usr/bin/env python3
"""Merge missing official named values (including nested style members).

Existing Huanghun values are never rewritten. Keys are checked across all XML
files in each configuration directory, not just the matching filename.
"""
import argparse
import copy
from pathlib import Path
from lxml import etree


def key(element):
    if not isinstance(element.tag, str) or not element.get('name'):
        return None
    tag = element.get('type') if element.tag == 'item' else element.tag
    return tag, element.get('name')


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument('--official', type=Path, default=Path('/home/ubuntu/Telegram-Android/TMessagesProj/src/main/res'))
    parser.add_argument('--target', type=Path, default=Path(__file__).resolve().parents[1] / 'TMessagesProj/src/main/res')
    parser.add_argument('--check', action='store_true')
    args = parser.parse_args()
    added = 0
    changed = 0
    xml_parser = etree.XMLParser(remove_blank_text=False, resolve_entities=False)
    for directory in sorted(args.official.glob('values*')):
        if not directory.is_dir():
            continue
        target_dir = args.target / directory.name
        target_dir.mkdir(parents=True, exist_ok=True)
        known = {}
        for file in sorted(target_dir.glob('*.xml')):
            root = etree.parse(str(file), xml_parser).getroot()
            for element in root:
                k = key(element)
                if k:
                    known[k] = element
        for source in sorted(directory.glob('*.xml')):
            official_root = etree.parse(str(source), xml_parser).getroot()
            missing = []
            for element in official_root:
                k = key(element)
                if k and k not in known:
                    missing.append(copy.deepcopy(element))
                    known[k] = element
            if not missing:
                continue
            target = target_dir / source.name
            text = target.read_text() if target.exists() else '<?xml version="1.0" encoding="utf-8"?>\n<resources>\n</resources>\n'
            if text.count('</resources>') != 1:
                raise ValueError(f'Invalid closing resources tag: {target}')
            fragments = []
            for element in missing:
                element.tail = None
                fragments.append('    ' + etree.tostring(element, encoding='unicode', with_tail=False))
            addition = '\n    <!-- Official 13.4.6 values required by migrated features. -->\n' + '\n'.join(fragments) + '\n'
            if not args.check:
                target.write_text(text.replace('</resources>', addition + '</resources>'))
                etree.parse(str(target), xml_parser)
            added += len(missing)
            changed += 1
            print(f'{"MISSING" if args.check else "MERGED"} {target.relative_to(args.target)}: {len(missing)} entries')
    print(f'{added} missing official resource entries in {changed} files')
    if args.check and added:
        raise SystemExit(1)


if __name__ == '__main__':
    main()
