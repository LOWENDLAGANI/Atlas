# Release keystore

`atlas-release.p12` is the release signing keystore. It is **not** in git (`*.p12` is ignored).
The same keystore and its passwords are stored in this repository's GitHub Actions secrets:

- `ATLAS_KEYSTORE_BASE64`: base64 of `atlas-release.p12`
- `ATLAS_STORE_PASSWORD`: keystore password
- `ATLAS_KEY_PASSWORD`: key password
- `ATLAS_KEY_ALIAS`: key alias (`atlas`)

Local Gradle builds read `keystore/keystore.properties`, which is also ignored. It must contain:

```properties
storeFile=keystore/atlas-release.p12
storePassword=...
keyAlias=atlas
keyPassword=...
```

Keep a backup of `atlas-release.p12` and `keystore.properties` outside the repo. If you lose
this keystore, you cannot sign an update for an app that was installed with it.

`gradle.properties` holds only the old development defaults. The local file and the
environment variables (`ATLAS_STORE_PASSWORD`, `ATLAS_KEY_PASSWORD`) override them.
