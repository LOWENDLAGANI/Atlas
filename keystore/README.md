# Release keystore

`atlas-release.p12` is a **local development keystore** that ships with the repo so that
`./gradlew assembleRelease` works out of the box. It is convenient, and it is not secret:
its passwords live in `gradle.properties`, and anyone with this repo can sign an APK with it.

Do not publish anything signed with it. Before a real release:

1. Generate your own keystore and keep it out of version control:

   ```bash
   keytool -genkeypair -keystore atlas-release.p12 -storetype PKCS12 \
     -alias atlas -keyalg RSA -keysize 2048 -validity 10000
   ```

2. Point the build at it with Gradle properties or environment variables instead of the
   committed defaults:

   ```properties
   atlas.storeFile=/absolute/path/to/atlas-release.p12
   atlas.storePassword=...
   atlas.keyAlias=atlas
   atlas.keyPassword=...
   ```

   `atlas.storePassword` and `atlas.keyPassword` also fall back to the `ATLAS_STORE_PASSWORD`
   and `ATLAS_KEY_PASSWORD` environment variables, which is the better option for CI.

3. Delete `atlas-release.p12` from the repo, or leave it — `*.p12` is gitignored, so either
   way it will never be committed.
