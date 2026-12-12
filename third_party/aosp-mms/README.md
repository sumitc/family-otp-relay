# AOSP MMS PDU code

Source: `platform/frameworks/opt/telephony`, branch `android10-release`,
directory `src/java/com/google/android/mms` (fetched 2026-12-12).

Files: `ContentType.java`, `InvalidHeaderValueException.java`,
`MmsException.java`, and the `pdu/` package (`PduParser`, `PduComposer`,
`PduPersister`, header and part models).

Vendored into `app/src/main/java/com/familyrelay/local/mms` with only the
package renamed from `com.google.android.mms` to `com.familyrelay.local.mms`.
The rename is required: Android's boot classpath already ships hidden classes
with the original name, and app classes cannot override them.

Licensed under the Apache License, Version 2.0 (see `LICENSE`). Upstream
copyright notices are kept in every file header.
