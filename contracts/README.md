# Pinned API contract

The device API contract this app is built against. `tototwende-web` owns it
(`contracts/openapi/api-v1.yaml` there); this folder holds a pinned copy (developer notes
`04-api-contracts.md` §1, `14-engineering-handbook.md` §1).

| File | What |
|---|---|
| `openapi/api-v1.yaml` | Byte-for-byte copy of the contract at the pinned version. Never edit it here. |
| `contract.lock` | The pinned `info.version`, where it came from (`source_ref`) and its SHA-256. |

Back to the [repository README](../README.md).

## What fails the build

`ContractDriftTest` (`core/network/src/test`) runs with `./gradlew test`, so in CI too. It fails when:

- the pinned file no longer matches `contract.lock` (someone edited it by hand);
- the app calls an endpoint that is not in the contract, not `x-status: implemented`, or takes
  or returns a different schema;
- a request sends a field the schema does not have, leaves out a required field, or can send a
  required field as null (nulls are left out of the JSON);
- a response field the app needs is not required by the contract;
- an enum value or limit the app uses (directions, field-log kinds, networks, max samples, max
  lengths) differs from the contract.

Kotlin classes are matched to schemas by name (`GpsTestRequest` to `#/components/schemas/GpsTestRequest`),
nested classes included. A new endpoint goes in `DeviceService` and in the test's `endpoints` table.

## Moving the pin

Moving the pin is its own PR (the web change is merged first):

```
./gradlew checkContractUpstream        # has tototwende-web's contract moved past the pin?
./gradlew pinContract test             # copy it here, rewrite contract.lock, see what drifted
```

`pinContract` reads `../web-engine/contracts/openapi/api-v1.yaml` (the sibling checkout in the
TotoTwende project folder) unless you pass `-PcontractSource=<path>`. It records the last commit
that touched the file, or a tag with `-PcontractRef=contracts-v1.2.0`. `tototwende-web` does not
publish tagged contract releases yet; once it does, pin tags instead of commits.
`checkContractUpstream` only warns unless `-PcontractStrict=true`.
