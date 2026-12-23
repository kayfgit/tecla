# Releasing Tecla

- Once, ever: make a signing key and give it to GitHub.
- For each version: raise the version number, name it in the changelog, and push a tag.
- GitHub then runs the checks, builds the installer and publishes it with the changelog.

## Once: the signing key

Android only installs an update that is signed with the same key as the version already on the phone. **Keep a backup of the
key and its password.** If they are lost, everyone has to uninstall Tecla before they can install a newer one.

1. Make the key. This asks for a password; use a long one and save it in a password manager.

   ```bash
   keytool -genkeypair -keystore release.keystore -storetype PKCS12 -alias tecla -keyalg RSA -keysize 4096 -validity 10000 -dname "CN=Tecla"
   ```

2. Turn it into text.

   ```bash
   # Linux
   base64 -w0 release.keystore > key.txt
   # macOS
   base64 -i release.keystore -o key.txt
   # Windows (PowerShell)
   [Convert]::ToBase64String([IO.File]::ReadAllBytes("$PWD\release.keystore")) | Set-Content key.txt
   ```

3. On GitHub, open **Settings → Secrets and variables → Actions** and add two repository secrets:

   | Name | Value |
   | --- | --- |
   | `RELEASE_KEYSTORE_BASE64` | everything in `key.txt` |
   | `RELEASE_KEYSTORE_PASSWORD` | the password |

4. Move `release.keystore` to a safe place outside this folder, and delete `key.txt`. Never commit either.

To try it, open **Actions → Release → Run workflow**. This builds the signed installer without publishing it; it is
attached to the run as `tecla-release`.

## Each version

1. In `app/build.gradle.kts`, change `versionName` (such as `0.3.0`) and add 1 to `versionCode`. Android refuses an update
   whose `versionCode` is not higher.
2. In `CHANGELOG.md`, add `## [0.3.0] - 2026-12-31` under `## [Unreleased]`, so that everything new belongs to it. Start it
   with two to four plain sentences on what is new: this section becomes the text of the release.
3. Merge that to `main` and wait for its checks to pass.
4. Tag it:

   ```bash
   git switch main && git pull
   git tag v0.3.0
   git push origin v0.3.0
   ```

A few minutes later the version is on the releases page, and the README's download link leads to it. The release stops
with an explanation if the tag and `versionName` differ, the changelog has nothing for that version, or the key is
missing.
