const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_123";
const BOB_UID = "bob_456";

const [emulatorHost, emulatorPortStr] = (
  process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085"
).split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

function validAutomationPayload(uid, timestamp = new Date(Date.now() - 5000)) {
  return {
    userId: uid,
    title: "Android API Boilerplate Builder",
    summary: "Generates Retrofit client code and Gradle dependency definitions.",
    voiceTranscript: "Build me a Retrofit API automation with Gradle dependencies",
    category: "DEV_BUILD",
    triggerType: "VOICE_COMMAND",
    triggerDetail: "Say 'Build API boilerplate' or tap Run",
    active: true,
    steps: [
      {
        order: 1,
        title: "Generate Retrofit Interface",
        actionType: "CODE_BOILERPLATE",
        instruction: "Generate a clean Kotlin Retrofit interface",
        target: "",
      },
      {
        order: 2,
        title: "Resolve Gradle Dependencies",
        actionType: "MANAGE_DEPENDENCIES",
        instruction: "List pinned Retrofit and OkHttp versions",
        target: "",
      },
    ],
    boilerplateFiles: [
      {
        fileName: "ApiService.kt",
        language: "kotlin",
        description: "Retrofit endpoint definitions",
        code: "interface ApiService { suspend fun ping(): String }",
      },
    ],
    dependencies: [
      {
        name: "com.squareup.okhttp3:okhttp",
        version: "4.12.0",
        manager: "Gradle",
        purpose: "HTTP transport layer",
      },
    ],
    runCount: 0,
    lastRunStatus: "NEVER_RUN",
    createdAt: timestamp,
    updatedAt: timestamp,
  };
}

function validRunPayload(uid, automationId, status = "SUCCESS", timestamp = new Date(Date.now() - 2000)) {
  return {
    userId: uid,
    automationId,
    automationTitle: "Android API Boilerplate Builder",
    status,
    summaryOutput: "Completed 2 of 2 steps successfully.",
    stepLogs: [
      {
        stepTitle: "Generate Retrofit Interface",
        actionType: "CODE_BOILERPLATE",
        status: "SUCCESS",
        output: "Generated ApiService.kt cleanly.",
      },
    ],
    durationMs: 1450,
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

test("Unauthenticated users cannot read or write automations or runs", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauthDb.collection(`users/${ALICE_UID}/automations`).get());
  await assertFails(unauthDb.collection(`users/${ALICE_UID}/runs`).get());
  await assertFails(
    unauthDb
      .collection(`users/${ALICE_UID}/automations`)
      .doc("auto_1")
      .set(validAutomationPayload(ALICE_UID))
  );
});

test("Authenticated owner can list empty user-scoped subcollections", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  await assertSucceeds(aliceDb.collection(`users/${ALICE_UID}/automations`).get());
  await assertSucceeds(aliceDb.collection(`users/${ALICE_UID}/runs`).get());
});

test("Authenticated owner: valid Kotlin create & all 3 partial update actions succeed", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const created = new Date(Date.now() - 10000);
  const autoRef = aliceDb.collection(`users/${ALICE_UID}/automations`).doc("auto_1");

  // Create matching AutomationRepository.createAutomation (no `id` key)
  await assertSucceeds(autoRef.set(validAutomationPayload(ALICE_UID, created)));
  await assertSucceeds(autoRef.get());

  // Action 1: Toggle active
  await assertSucceeds(
    autoRef.update({
      active: false,
      updatedAt: new Date(Date.now() - 5000),
    })
  );

  // Action 2: Record run stats
  await assertSucceeds(
    autoRef.update({
      runCount: 1,
      lastRunStatus: "SUCCESS",
      updatedAt: new Date(Date.now() - 3000),
    })
  );

  // Action 3: Full automation workflow edit
  await assertSucceeds(
    autoRef.update({
      title: "Updated API Boilerplate Builder",
      summary: "Includes Hilt DI module and OkHttp interceptor.",
      voiceTranscript: "Add Hilt and OkHttp interceptor",
      category: "DEV_BUILD",
      triggerType: "MANUAL",
      triggerDetail: "Tap Run anytime",
      active: true,
      steps: [],
      boilerplateFiles: [],
      dependencies: [],
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Owner delete succeeds
  await assertSucceeds(autoRef.delete());
});

test("Rejects shadow fields, @DocumentId 'id' key, immutable tampering, and future timestamps", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const created = new Date(Date.now() - 10000);
  const autos = aliceDb.collection(`users/${ALICE_UID}/automations`);

  // Reject extra @DocumentId 'id' field on create
  await assertFails(
    autos.doc("auto_bad_id").set({
      id: "auto_bad_id",
      ...validAutomationPayload(ALICE_UID, created),
    })
  );

  // Reject shadow/ghost field
  await assertFails(
    autos.doc("auto_ghost").set({
      ...validAutomationPayload(ALICE_UID, created),
      isAdmin: true,
    })
  );

  // Reject tampered future timestamp
  await assertFails(
    autos.doc("auto_future").set(
      validAutomationPayload(ALICE_UID, new Date(Date.now() + 60000))
    )
  );

  // Reject invalid category enum
  await assertFails(
    autos.doc("auto_bad_cat").set({
      ...validAutomationPayload(ALICE_UID, created),
      category: "INVALID_CATEGORY",
    })
  );

  // Setup valid doc to test update guards
  await assertSucceeds(autos.doc("auto_guard").set(validAutomationPayload(ALICE_UID, created)));

  // Reject modifying immutable createdAt
  await assertFails(
    autos.doc("auto_guard").update({
      createdAt: new Date(Date.now() - 1000),
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Reject value poisoning on allowlisted key
  await assertFails(
    autos.doc("auto_guard").update({
      active: "not_a_boolean",
      updatedAt: new Date(Date.now() - 1000),
    })
  );
});

test("AutomationRun enforces parent existence & terminal state locking", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const runs = aliceDb.collection(`users/${ALICE_UID}/runs`);

  // Orphan run (parent automation does not exist) must fail
  await assertFails(
    runs.doc("run_orphan").set(validRunPayload(ALICE_UID, "nonexistent_auto"))
  );

  // Create parent automation first
  await assertSucceeds(
    aliceDb
      .collection(`users/${ALICE_UID}/automations`)
      .doc("auto_parent")
      .set(validAutomationPayload(ALICE_UID))
  );

  // Create RUNNING run succeeds
  const runRef = runs.doc("run_1");
  await assertSucceeds(runRef.set(validRunPayload(ALICE_UID, "auto_parent", "RUNNING")));

  // Transition RUNNING -> SUCCESS succeeds
  await assertSucceeds(
    runRef.update({
      status: "SUCCESS",
      summaryOutput: "Finished cleanly.",
      stepLogs: [],
      durationMs: 2100,
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Terminal state lock: modifying an already SUCCESS run must fail
  await assertFails(
    runRef.update({
      status: "FAILED",
      summaryOutput: "Tampered after completion",
      stepLogs: [],
      durationMs: 999,
      updatedAt: new Date(Date.now() - 200),
    })
  );

  // Owner can delete run log
  await assertSucceeds(runRef.delete());
});

test("Cross-user isolation: Bob cannot read, list, create, update, or delete Alice's data", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();

  await assertSucceeds(
    aliceDb
      .collection(`users/${ALICE_UID}/automations`)
      .doc("alice_auto")
      .set(validAutomationPayload(ALICE_UID))
  );
  await assertSucceeds(
    aliceDb
      .collection(`users/${ALICE_UID}/runs`)
      .doc("alice_run")
      .set(validRunPayload(ALICE_UID, "alice_auto"))
  );

  await assertFails(bobDb.collection(`users/${ALICE_UID}/automations`).get());
  await assertFails(bobDb.collection(`users/${ALICE_UID}/automations`).doc("alice_auto").get());
  await assertFails(
    bobDb
      .collection(`users/${ALICE_UID}/automations`)
      .doc("alice_auto")
      .update({ active: false, updatedAt: new Date(Date.now() - 1000) })
  );
  await assertFails(bobDb.collection(`users/${ALICE_UID}/automations`).doc("alice_auto").delete());
  await assertFails(bobDb.collection(`users/${ALICE_UID}/runs`).get());
  await assertFails(bobDb.collection(`users/${ALICE_UID}/runs`).doc("alice_run").delete());

  // Bob cannot spoof Alice's UID inside his own collection
  await assertFails(
    bobDb
      .collection(`users/${BOB_UID}/automations`)
      .doc("spoof")
      .set(validAutomationPayload(ALICE_UID))
  );
});
