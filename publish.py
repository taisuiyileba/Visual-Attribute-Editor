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

ROOT = Path(__file__).resolve().parent
API = 'https://minecraft.curseforge.com/api'
FORBIDDEN_PREFIXES = (
    'top/theillusivec4/',
    'mezz/jei/',
    'org/junit/',
    'net/minecraftforge/',
)


RELEASE_NOTES = {
    '1.1.0': """\
- 新增单件可视化附魔编辑：支持为任意物品、附魔书及普通书（自动转换为附魔书）添加、调整等级或移除原版与第三方模组附魔，提供拼音/同义词/来源模组检索、智能适配筛选、原版冲突提示（支持强制共存）以及完整无损回滚。 Added a visual single-item Enchantment Editor supporting vanilla, Enchanted Books (including automatic Book-to-Enchanted-Book conversion), and modded enchantments, with Pinyin/synonym/mod search, compatibility filtering, non-blocking conflict hints, custom levels, and lossless rollback.
- 接入 Forge 原生更新检查（`updateJSONURL`）与主页链接（`displayURL`），在主菜单 Mods 列表提供无打扰的新版本提醒。 Added Forge native update checking (`updateJSONURL`) and mod homepage link (`displayURL`) for non-intrusive update badges in the Mods screen.""",
    '1.1.1': """\
- 新增可选神化（Apotheosis）适配：单件装备可编辑稀有度、词缀及强度，替换镶嵌宝石并调整纯度；同类与批量规则可设置基础孔数。Added optional Apotheosis support: edit equipment rarity, affixes and rolls, replace socketed gems, and adjust gem purity. Item-wide and batch rules can set base socket counts.
- 工作台新增按模块浏览和快捷操作。右侧现在预览神化草稿对角色属性和预估 DPS 的影响，并按事件生效后的实际孔数显示容量。普通物品提示不再附加 VAE 修改徽章。Browse the workbench by module and use context-sensitive actions. The inspector previews draft changes to character stats and estimated DPS, and shows event-adjusted socket capacity. Inventory tooltips no longer carry VAE modification badges.
- 单件编辑不会把神化词缀或宝石加成写死在原版属性中；套用模板或编辑、拆分一叠宝石后分别镶嵌，也能保留独立加成。Instance edits keep affix and gem bonuses separate from stored vanilla attributes. Gems retain independent bonuses when applying presets or socketing gems split from an edited stack.
- 两个 TOML 配置移至 `config/vae/`。新安装默认使用全局规则；升级保留旧文件并尊重显式设置的 `false`，新旧并存时优先使用新文件。旧世界规则与备份不会移动或合并。Both TOMLs now live under `config/vae/`. Global rule storage is the default. Existing files at the new paths take priority; upgrades keep the old TOMLs and respect an explicit `false`. World rules and backups are not moved or merged.""",
}


def gradle_property(name, root=ROOT):
    for line in (root / 'gradle.properties').read_text(encoding='utf-8').splitlines():
        key, separator, value = line.partition('=')
        if separator and key.strip() == name:
            return value.strip()
    raise ValueError(f'{name} is missing from gradle.properties')


def prepare(root=ROOT, release_type=None):
    config = json.loads((root / 'curseforge.json').read_text(encoding='utf-8'))
    version = gradle_property('mod_version', root)
    expected_mod_id = gradle_property('mod_id', root)
    jar = root / 'build/libs' / f"{config['artifact']}-{version}.jar"
    if not jar.is_file():
        raise FileNotFoundError(f"Built jar not found: {jar}. Run './gradlew build' first.")
    if version not in RELEASE_NOTES:
        raise ValueError(f'Add release notes for {version} to RELEASE_NOTES in publish.py')
    changelog = f'# {version}\n\n{RELEASE_NOTES[version]}'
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
        raise ValueError(f'Existing upload receipt needs checking on CurseForge before retrying: {receipt_path}')
    body, content_type = multipart(plan['metadata'], plan['jar'])
    request = urllib.request.Request(
        f"{API}/projects/{config['project_id']}/upload-file", data=body, method='POST', headers={
            'X-Api-Token': token, 'Content-Type': content_type,
            'User-Agent': f"VisualAttributeEditor-release/{plan['version']}",
        })
    receipt = dict(identity, status='uploading')
    # Reserve this version exclusively, including across concurrent invocations.
    receipt_path.parent.mkdir(parents=True, exist_ok=True)
    with receipt_path.open('x', encoding='utf-8') as marker:
        json.dump(receipt, marker, indent=2)
    try:
        with urllib.request.urlopen(request, timeout=120) as response:
            result = json.load(response)
        file_id = result.get('id')
        if not isinstance(file_id, int) or file_id <= 0:
            raise ValueError('Upload response did not contain a valid CurseForge file ID')
    except urllib.error.HTTPError as error:
        receipt.update(status='unknown', http_status=error.code)
        save_receipt(receipt_path, receipt)
        raise RuntimeError(f"Upload returned HTTP {error.code}; check the author dashboard before retrying.") from None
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
    parser.add_argument('--check', action='store_true', help='Explicit offline preflight (the default)')
    parser.add_argument('--upload', action='store_true', help='Upload after validation; default only previews metadata')
    parser.add_argument('--sync-updates', action='store_true', help='Sync Forge updates.json from the embedded release notes')
    parser.add_argument('--tokens', type=Path, help='BossesRiseDelight-compatible api_tokens.json; never copied or logged')
    parser.add_argument('--release-type', choices=['release', 'beta', 'alpha'],
                        help='Override CurseForge release type (defaults to curseforge.json or release)')
    args = parser.parse_args()
    if args.check and (args.upload or args.sync_updates):
        parser.error('--check cannot be combined with write actions')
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
