const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_uid_123";
const BOB_UID = "bob_uid_456";

const [emulatorHost, emulatorPortStr] = (
  process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085"
).split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

function validRepoPayload(uid, createdAt, updatedAt) {
  return {
    userId: uid,
    fullName: "android/nowinandroid",
    owner: "android",
    repoName: "nowinandroid",
    ownerAvatarUrl: "https://avatars.githubusercontent.com/u/32689599",
    htmlUrl: "https://github.com/android/nowinandroid",
    description: "A fully functional Android app built with Kotlin and Jetpack Compose.",
    defaultBranch: "main",
    primaryLanguage: "Kotlin",
    stars: 18500,
    sizeKb: 24000,
    verdictCode: "CONVERTIBLE",
    frameworkCode: "ANDROID_GRADLE",
    frameworkLabelAr: "تطبيق أندرويد أصلي (Kotlin / Gradle)",
    summaryAr: "المشروع قابل للتحويل مباشرة إلى ملف APK.",
    reasonsAr: ["تم العثور على إعدادات Android Gradle"],
    inspectedAt: Date.now() - 2000,
    createdAt,
    updatedAt,
  };
}

function validBuildJobPayload(uid, createdAt, updatedAt) {
  return {
    userId: uid,
    sourceRepoFullName: "android/nowinandroid",
    buildRepoOwner: "alice",
    buildRepoName: "nowinandroid",
    branch: "main",
    workflowFileName: "repo2apk-build.yml",
    runId: 10042,
    status: "queued",
    htmlUrl: "https://github.com/alice/nowinandroid/actions/runs/10042",
    frameworkLabelAr: "تطبيق أندرويد أصلي (Kotlin / Gradle)",
    createdAt,
    updatedAt,
  };
}

before(async () => {
  const rules = fs.readFileSync("./firestore.rules", "utf8");
  testEnv = await initializeTestEnvironment({
    projectId: PROJECT_ID,
    firestore: {
      rules,
      host: emulatorHost,
      port: emulatorPort,
    },
  });
});

after(async () => {
  if (testEnv) {
    await testEnv.cleanup();
  }
});

beforeEach(async () => {
  if (testEnv) {
    await testEnv.clearFirestore();
  }
});

test("Unauthenticated user cannot read or write inspected_repos or build_jobs", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  const now = new Date(Date.now() - 1000);

  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("inspected_repos").get()
  );
  await assertFails(
    unauthDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("inspected_repos")
      .doc("android_nowinandroid")
      .set(validRepoPayload(ALICE_UID, now, now))
  );
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("build_jobs").get()
  );
  await assertFails(
    unauthDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("build_jobs")
      .doc("job_1")
      .set(validBuildJobPayload(ALICE_UID, now, now))
  );
});

test("Owner can create, list, get, update, and delete inspected_repos", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const created = new Date(Date.now() - 10000);
  const updated = new Date(Date.now() - 1000);
  const docRef = aliceDb
    .collection("users")
    .doc(ALICE_UID)
    .collection("inspected_repos")
    .doc("android_nowinandroid");

  await assertSucceeds(docRef.set(validRepoPayload(ALICE_UID, created, created)));
  await assertSucceeds(docRef.get());
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("inspected_repos").get()
  );

  await assertSucceeds(
    docRef.update({
      stars: 18550,
      summaryAr: "تحديث ملخص الفحص",
      inspectedAt: Date.now() - 500,
      updatedAt: updated,
    })
  );

  // Reject immutable createdAt or fullName modification
  await assertFails(
    docRef.update({
      createdAt: updated,
      updatedAt: updated,
    })
  );
  await assertFails(
    docRef.update({
      fullName: "other/repo",
      updatedAt: updated,
    })
  );

  // Reject shadow/ghost field or @DocumentId 'id' field
  await assertFails(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("inspected_repos")
      .doc("android_shadow")
      .set({
        ...validRepoPayload(ALICE_UID, created, created),
        id: "android_shadow",
      })
  );

  // Reject future timestamp
  await assertFails(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("inspected_repos")
      .doc("android_future")
      .set(
        validRepoPayload(
          ALICE_UID,
          new Date(Date.now() + 60000),
          new Date(Date.now() + 60000)
        )
      )
  );

  await assertSucceeds(docRef.delete());
});

test("Owner can create, list, update status/artifact, and delete build_jobs", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const created = new Date(Date.now() - 10000);
  const updated = new Date(Date.now() - 1000);
  const docRef = aliceDb
    .collection("users")
    .doc(ALICE_UID)
    .collection("build_jobs")
    .doc("job_10042");

  await assertSucceeds(docRef.set(validBuildJobPayload(ALICE_UID, created, created)));
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("build_jobs").get()
  );

  // Mirror Kotlin partial update on status refresh
  await assertSucceeds(
    docRef.update({
      runId: 10042,
      status: "completed",
      conclusion: "success",
      htmlUrl: "https://github.com/alice/nowinandroid/actions/runs/10042",
      artifactId: 991,
      artifactName: "app-debug-apk",
      artifactSizeBytes: 12456789,
      artifactDownloadUrl:
        "https://api.github.com/repos/alice/nowinandroid/actions/artifacts/991/zip",
      updatedAt: updated,
    })
  );

  // Reject modifying immutable sourceRepoFullName
  await assertFails(
    docRef.update({
      sourceRepoFullName: "tampered/repo",
      updatedAt: updated,
    })
  );

  await assertSucceeds(docRef.delete());
});

test("Cross-user isolation: Alice cannot read, list, write, or delete Bob's data", async () => {
  const created = new Date(Date.now() - 10000);
  await testEnv.withSecurityRulesDisabled(async (context) => {
    const db = context.firestore();
    await db
      .collection("users")
      .doc(BOB_UID)
      .collection("inspected_repos")
      .doc("bob_repo")
      .set(validRepoPayload(BOB_UID, created, created));
    await db
      .collection("users")
      .doc(BOB_UID)
      .collection("build_jobs")
      .doc("bob_job")
      .set(validBuildJobPayload(BOB_UID, created, created));
  });

  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  await assertFails(
    aliceDb.collection("users").doc(BOB_UID).collection("inspected_repos").get()
  );
  await assertFails(
    aliceDb
      .collection("users")
      .doc(BOB_UID)
      .collection("inspected_repos")
      .doc("bob_repo")
      .get()
  );
  await assertFails(
    aliceDb
      .collection("users")
      .doc(BOB_UID)
      .collection("inspected_repos")
      .doc("bob_repo")
      .delete()
  );
  await assertFails(
    aliceDb.collection("users").doc(BOB_UID).collection("build_jobs").get()
  );
  await assertFails(
    aliceDb
      .collection("users")
      .doc(BOB_UID)
      .collection("build_jobs")
      .doc("bob_job")
      .update({ status: "completed", updatedAt: new Date(Date.now() - 500) })
  );
});
