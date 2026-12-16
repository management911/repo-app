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

function validInspectedRepoPayload(uid, timestamp = new Date(Date.now() - 2000)) {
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
    stars: 17500,
    sizeKb: 4200,
    verdictCode: "CONVERTIBLE",
    frameworkCode: "ANDROID_GRADLE",
    frameworkLabelAr: "Android Gradle (Kotlin)",
    summaryAr: "مشروع أندرويد جاهز للتحويل والبناء إلى ملف APK.",
    reasonsAr: ["تم العثور على build.gradle.kts", "يحتوي على AndroidManifest.xml"],
    inspectedAt: Date.now() - 2000,
    createdAt: timestamp,
    updatedAt: timestamp,
  };
}

function validBuildJobPayload(uid, timestamp = new Date(Date.now() - 2000)) {
  return {
    userId: uid,
    sourceRepoFullName: "android/nowinandroid",
    buildRepoOwner: "alice-gh",
    buildRepoName: "nowinandroid",
    branch: "main",
    workflowFileName: "repo2apk-build.yml",
    runId: 987654321,
    status: "queued",
    htmlUrl: "https://github.com/alice-gh/nowinandroid/actions/runs/987654321",
    frameworkLabelAr: "Android Gradle (Kotlin)",
    createdAt: timestamp,
    updatedAt: timestamp,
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
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("inspected_repos").get()
  );
  await assertFails(
    unauthDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("inspected_repos")
      .doc("android_nowinandroid_1")
      .set(validInspectedRepoPayload(ALICE_UID))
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
      .set(validBuildJobPayload(ALICE_UID))
  );
});

test("Owner can create, list, get, update, and delete inspected_repos", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const repoCol = aliceDb.collection("users").doc(ALICE_UID).collection("inspected_repos");
  const repoRef = repoCol.doc("android_nowinandroid_abc123");

  // Empty collection list succeeds without undefined existing() evaluation
  await assertSucceeds(repoCol.get());

  // Valid create mirrors Kotlin upsertInspectedRepo (no @DocumentId `id` field)
  await assertSucceeds(repoRef.set(validInspectedRepoPayload(ALICE_UID)));
  await assertSucceeds(repoRef.get());
  await assertSucceeds(repoCol.get());

  // Verify WEB_WRAPPABLE (e.g., excalidraw/excalidraw) and NOT_CONVERTIBLE verdicts succeed
  await assertSucceeds(
    repoCol.doc("excalidraw_excalidraw_5rzf0x").set({
      ...validInspectedRepoPayload(ALICE_UID),
      fullName: "excalidraw/excalidraw",
      owner: "excalidraw",
      repoName: "excalidraw",
      verdictCode: "WEB_WRAPPABLE",
      frameworkCode: "WEB_FRONTEND",
    })
  );
  await assertSucceeds(
    repoCol.doc("pallets_flask_xyz123").set({
      ...validInspectedRepoPayload(ALICE_UID),
      fullName: "pallets/flask",
      owner: "pallets",
      repoName: "flask",
      verdictCode: "NOT_CONVERTIBLE",
      frameworkCode: "PYTHON",
    })
  );

  // Valid partial update preserves immutable fields
  await assertSucceeds(
    repoRef.update({
      stars: 18000,
      summaryAr: "تقرير محدث لمشروع أندرويد جاهز للبناء.",
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Reject mutating immutable createdAt or fullName
  await assertFails(
    repoRef.update({
      createdAt: new Date(Date.now() - 100),
      updatedAt: new Date(Date.now() - 100),
    })
  );
  await assertFails(
    repoRef.update({
      fullName: "other/repo",
      updatedAt: new Date(Date.now() - 100),
    })
  );

  // Reject ghost field / @DocumentId `id` field on create
  await assertFails(
    repoCol.doc("ghost_repo_1").set({
      ...validInspectedRepoPayload(ALICE_UID),
      id: "ghost_repo_1",
    })
  );

  // Reject future timestamp
  await assertFails(
    repoCol.doc("future_repo_1").set(
      validInspectedRepoPayload(ALICE_UID, new Date(Date.now() + 60000))
    )
  );

  // Delete succeeds
  await assertSucceeds(repoRef.delete());
});

test("Owner can create, list, update status/artifact, and delete build_jobs", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const jobsCol = aliceDb.collection("users").doc(ALICE_UID).collection("build_jobs");
  const jobRef = jobsCol.doc("job_alice_gh_nowinandroid_987654321");

  await assertSucceeds(jobsCol.get());
  await assertSucceeds(jobRef.set(validBuildJobPayload(ALICE_UID)));
  await assertSucceeds(jobsCol.get());

  // Partial update mirroring Kotlin refreshBuildJob
  await assertSucceeds(
    jobRef.update({
      status: "completed",
      conclusion: "success",
      artifactId: 554433,
      artifactName: "app-release-apk",
      artifactSizeBytes: 14500000,
      artifactDownloadUrl: "https://api.github.com/repos/alice-gh/nowinandroid/actions/artifacts/554433/zip",
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Reject mutating immutable sourceRepoFullName
  await assertFails(
    jobRef.update({
      sourceRepoFullName: "tampered/repo",
      updatedAt: new Date(Date.now() - 200),
    })
  );

  await assertSucceeds(jobRef.delete());
});

test("Cross-user isolation: Alice cannot read, list, write, or delete Bob's data", async () => {
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db
      .collection("users")
      .doc(BOB_UID)
      .collection("inspected_repos")
      .doc("bob_repo_1")
      .set(validInspectedRepoPayload(BOB_UID));
    await db
      .collection("users")
      .doc(BOB_UID)
      .collection("build_jobs")
      .doc("bob_job_1")
      .set(validBuildJobPayload(BOB_UID));
  });

  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobRepos = aliceDb.collection("users").doc(BOB_UID).collection("inspected_repos");
  const bobJobs = aliceDb.collection("users").doc(BOB_UID).collection("build_jobs");

  await assertFails(bobRepos.get());
  await assertFails(bobRepos.doc("bob_repo_1").get());
  await assertFails(bobRepos.doc("bob_repo_1").delete());
  await assertFails(bobJobs.get());
  await assertFails(bobJobs.doc("bob_job_1").update({ status: "cancelled" }));
});
