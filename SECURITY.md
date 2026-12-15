# Security policy

## Supported versions

DialogAPI, Oathbound, and Wayfinder receive security fixes on the latest `1.x` release line targeting Paper 1.21.11 through 26.4. The `+1.21.11` JARs run on Java 21 for Paper 1.21.11 through 26.2, and the `+26.3` JARs run on Java 25 for Paper 26.3 through 26.4.

## Verifying release downloads

Every GitHub Release lists the SHA-256 hash for each JAR file in the release notes and asset metadata. Verify the downloaded JAR files for your server version against those hashes before placing them in your server's `plugins/` folder:

```bash
sha256sum \
  DialogAPI-1.0.0+1.21.11.jar DialogAPI-1.0.0+26.3.jar \
  Oathbound-1.0.0+1.21.11.jar Oathbound-1.0.0+26.3.jar \
  Wayfinder-1.0.0+1.21.11.jar Wayfinder-1.0.0+26.3.jar
```

On Windows PowerShell:

```powershell
Get-FileHash DialogAPI-1.0.0+1.21.11.jar -Algorithm SHA256
```

## Reporting a vulnerability

Do not open a public issue for a security vulnerability. Report it privately through GitHub Security Advisories on this repository, or contact the repository owner directly.

Include the affected plugin version, Paper version, Java version, and any relevant server log excerpt.
