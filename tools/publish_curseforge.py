"""Preview or upload built Visual Attribute Editor releases to CurseForge.

Based on the BossesRiseDelight CurseForge publisher. No third-party Python packages required.
API: https://support.curseforge.com/support/solutions/articles/9000197321
"""
from pathlib import Path
import argparse
import hashlib
import json
import os
import re
import struct
import sys
import urllib.error
import urllib.request
import uuid
import zipfile
from release_common import ROOT, mod_id, mod_version, release_config, release_jar

API = 'https://minecraft.curseforge.com/api'
FORBIDDEN_PREFIXES = (
    'top/theillusivec4/',
    'mezz/jei/',
    'org/junit/',
    'net/minecraftforge/',
)


def prepare(root=ROOT, release_type=None):
    config = release_config(root)
    version = mod_version(root)
    expected_mod_id = mod_id(root)
    jar = release_jar(root)
    if not jar.is_file():
        raise FileNotFoundError(f"Built jar not found: {jar}. Run './gradlew build' first.")
    changelog_path = root / f'CHANGELOG-{version}.md'
    changelog = changelog_path.read_text(encoding='utf-8').replace('\r\n', '\n').strip()
    if not changelog.startswith(f'# {version}\n'):
        raise ValueError(f'Changelog heading in {changelog_path.name} does not match {version}')
    metadata_file = 'META-INF/' + ('mods.toml' if config['loader'] == 'Forge' else 'neoforge.mods.toml')
    with zipfile.ZipFile(jar) as archive:
        names = archive.namelist()
        if metadata_file not in names:
            raise ValueError(f'{jar.name}: missing {metadata_file}')
        mod_toml = archive.read(metadata_file).decode('utf-8')
        embedded_version = re.search(r'^version\s*=\s*"([^"]+)"', mod_toml, re.MULTILINE)
        if not embedded_version or embedded_version.group(1) != version:
            raise ValueError(f'{jar.name}: embedded mod version does not match {version}')
        if not re.search(rf'^modId\s*=\s*"{re.escape(expected_mod_id)}"', mod_toml, re.MULTILINE):
            raise ValueError(f'{jar.name}: incorrect mod ID (expected {expected_mod_id})')
        for required_entry in (f'{expected_mod_id}.mixins.json', f'{expected_mod_id}.refmap.json'):
            if required_entry not in names:
                raise ValueError(f'{jar.name}: missing required mixin file {required_entry}')
        if any(name.startswith(FORBIDDEN_PREFIXES) for name in names):
            raise ValueError(f'{jar.name}: development or dependency classes are present')
        for name in names:
            if name.endswith('.class'):
                major = struct.unpack('>H', archive.read(name)[6:8])[0]
                if major != config['java'] + 44:
                    raise ValueError(f'{jar.name}: incorrect Java bytecode version in {name}')
    projects = [
        {'slug': slug, 'type': 'requiredDependency'} for slug in config.get('dependencies', [])
    ] + [
        {'slug': slug, 'type': 'optionalDependency'} for slug in config.get('optional_dependencies', [])
    ]
    metadata = {
        'changelog': changelog,
        'changelogType': 'markdown',
        'displayName': jar.name,
        'gameVersions': config['game_versions'],
        'releaseType': release_type or config.get('release_type', 'release'),
    }
    if projects:
        metadata['relations'] = {'projects': projects}
    return {
        'root': root, 'config': config, 'version': version, 'jar': jar, 'metadata': metadata,
        'sha256': hashlib.sha256(jar.read_bytes()).hexdigest(),
        'metadata_sha256': hashlib.sha256(json.dumps(metadata, sort_keys=True).encode('utf-8')).hexdigest(),
    }


def load_token(path=None):
    token = os.environ.get('CURSEFORGE_API_TOKEN', '').strip()
    if not token:
        path = path or ROOT / 'api_tokens.json'
        value = json.loads(path.read_text(encoding='utf-8-sig'))
        token = value['curseforge']['token'].strip()
    if not token:
        raise ValueError('Provide CURSEFORGE_API_TOKEN or --tokens with a configured curseforge.token')
    return token


def validate_game_versions(plan, token):
    request = urllib.request.Request(API + '/game/versions', headers={
        'X-Api-Token': token, 'User-Agent': 'VisualAttributeEditor-release'})
    with urllib.request.urlopen(request, timeout=45) as response:
        versions = {entry['id']: entry['name'] for entry in json.load(response)}
    config = plan['config']
    expected = [config['minecraft'], config['loader'], 'Client', 'Server', f"Java {config['java']}"]
    actual = [versions.get(identifier) for identifier in config['game_versions']]
    if actual != expected:
        raise ValueError(f"CurseForge version tags do not match {config['minecraft']} / {config['loader']}: {actual}")


def multipart(metadata, jar):
    boundary = 'VisualAttributeEditor-' + uuid.uuid4().hex
    body = (
        f'--{boundary}\r\nContent-Disposition: form-data; name="metadata"\r\n'
        'Content-Type: application/json; charset=utf-8\r\n\r\n'
    ).encode('utf-8')
    body += json.dumps(metadata, ensure_ascii=False).encode('utf-8')
    body += (
        f'\r\n--{boundary}\r\nContent-Disposition: form-data; name="file"; filename="{jar.name}"\r\n'
        'Content-Type: application/java-archive\r\n\r\n'
    ).encode('utf-8')
    body += jar.read_bytes() + f'\r\n--{boundary}--\r\n'.encode('ascii')
    return body, f'multipart/form-data; boundary={boundary}'


def save_receipt(path, receipt):
    path.parent.mkdir(parents=True, exist_ok=True)
    temporary = path.with_suffix('.tmp')
    temporary.write_text(json.dumps(receipt, indent=2) + '\n', encoding='utf-8')
    temporary.replace(path)


def format_update_changelog(markdown_changelog):
    lines = []
    for raw_line in markdown_changelog.splitlines()[1:]:
        line = raw_line.strip()
        if not line:
            continue
        if line.startswith(('- ', '* ')):
            line = line[2:].strip()
        lines.append(line)
    return '\n'.join(lines)


def sync_updates_json(plan):
    root = plan['root']
    config = plan['config']
    version = plan['version']
    mc_version = config['minecraft']
    release_type = plan['metadata']['releaseType']
    updates_path = root / 'updates.json'
    if updates_path.is_file():
        data = json.loads(updates_path.read_text(encoding='utf-8'))
    else:
        data = {}

    homepage = f"https://www.curseforge.com/minecraft/mc-mods/{config['slug']}"
    existing_entries = data.get(mc_version)
    if not isinstance(existing_entries, dict):
        existing_entries = {}
    new_entries = {version: format_update_changelog(plan['metadata']['changelog'])}
    for old_ver, old_note in existing_entries.items():
        if old_ver != version:
            new_entries[old_ver] = old_note

    promos = data.get('promos')
    if not isinstance(promos, dict):
        promos = {}
    promos[f'{mc_version}-latest'] = version
    if release_type == 'release':
        promos[f'{mc_version}-recommended'] = version

    ordered = {'homepage': homepage}
    for key, value in data.items():
        if key not in ('homepage', mc_version, 'promos'):
            ordered[key] = value
    ordered[mc_version] = new_entries
    ordered['promos'] = promos

    temporary = updates_path.with_suffix('.json.tmp')
    temporary.write_text(json.dumps(ordered, indent=2, ensure_ascii=False) + '\n', encoding='utf-8')
    temporary.replace(updates_path)
    print(f'Updated {updates_path.name} for {mc_version} -> {version} ({release_type}).')
    return updates_path


def upload(plan, token):
    config = plan['config']
    receipt_path = plan['root'] / 'release' / f"curseforge-{plan['version']}.json"
    identity = {key: plan[key] for key in ['version', 'sha256', 'metadata_sha256']}
    identity.update(project_id=config['project_id'], filename=plan['jar'].name)
    if receipt_path.exists():
        previous = json.loads(receipt_path.read_text(encoding='utf-8'))
        if any(previous.get(key) != value for key, value in identity.items()):
            raise ValueError(f'Release differs from the previous upload receipt: {receipt_path}')
        if previous.get('file_id'):
            print(f"Already uploaded: {previous['url']}")
            return previous
        if previous.get('status') in ['uploading', 'unknown']:
            raise ValueError(f'Previous upload outcome needs checking on CurseForge before retrying: {receipt_path}')
    body, content_type = multipart(plan['metadata'], plan['jar'])
    request = urllib.request.Request(
        f"{API}/projects/{config['project_id']}/upload-file", data=body, method='POST', headers={
            'X-Api-Token': token, 'Content-Type': content_type,
            'User-Agent': f"VisualAttributeEditor-release/{plan['version']}",
        })
    receipt = dict(identity, status='uploading')
    save_receipt(receipt_path, receipt)
    try:
        with urllib.request.urlopen(request, timeout=120) as response:
            result = json.load(response)
        file_id = result.get('id')
        if not isinstance(file_id, int) or file_id <= 0:
            raise ValueError('Upload response did not contain a valid CurseForge file ID')
    except urllib.error.HTTPError as error:
        detail = ''
        try:
            detail = error.read().decode('utf-8', errors='replace').strip()
        except OSError:
            pass
        receipt.update(status='failed', http_status=error.code)
        save_receipt(receipt_path, receipt)
        suffix = f': {detail}' if detail else ''
        raise RuntimeError(f"CurseForge rejected {plan['jar'].name}: HTTP {error.code}{suffix}") from None
    except (OSError, ValueError):
        receipt['status'] = 'unknown'
        save_receipt(receipt_path, receipt)
        raise
    receipt.update(status='uploaded', file_id=file_id,
                   url=f"https://www.curseforge.com/minecraft/mc-mods/{config['slug']}/files/{file_id}")
    save_receipt(receipt_path, receipt)
    print(f"Uploaded: {receipt['url']}")
    return receipt


def main():
    if hasattr(sys.stdout, 'reconfigure'):
        sys.stdout.reconfigure(encoding='utf-8')
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--upload', action='store_true', help='Upload after validation; default only previews metadata')
    parser.add_argument('--sync-updates', action='store_true', help='Sync Forge updates.json from CHANGELOG-<version>.md')
    parser.add_argument('--tokens', type=Path, help='BossesRiseDelight-compatible api_tokens.json; never copied or logged')
    parser.add_argument('--release-type', choices=['release', 'beta', 'alpha'],
                        help='Override CurseForge release type (defaults to curseforge.json or release)')
    args = parser.parse_args()
    plan = prepare(ROOT, release_type=args.release_type)
    print(json.dumps({
        'project_id': plan['config']['project_id'], 'jar': str(plan['jar']),
        'sha256': plan['sha256'], 'metadata': plan['metadata'],
    }, indent=2, ensure_ascii=False))
    if args.sync_updates and not args.upload:
        sync_updates_json(plan)
        return
    if not args.upload:
        print('Preview complete. Use --upload to publish this file (or --sync-updates to refresh updates.json).')
        return
    token = load_token(args.tokens)
    validate_game_versions(plan, token)
    upload(plan, token)
    sync_updates_json(plan)


if __name__ == '__main__':
    try:
        main()
    except (OSError, ValueError, RuntimeError, KeyError, zipfile.BadZipFile) as error:
        raise SystemExit(str(error)) from None
