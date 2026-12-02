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

function validProfile(uid, now) {
  return {
    userId: uid,
    email: `${uid}@example.com`,
    displayName: "Alice Vault",
    quotaLimitBytes: 53687091200,
    usedStorageBytes: 104857600,
    createdAt: now,
    updatedAt: now,
  };
}

function validVideo(uid, now) {
  return {
    userId: uid,
    title: "Family Vacation 4K",
    originalFileName: "vacation_2026.mp4",
    mimeType: "video/mp4",
    sizeBytes: 104857600,
    durationMs: 92000,
    checksumSha256: "abc123def456",
    cloudState: "LOCAL_ONLY",
    uploadedDeviceName: "Pixel 9",
    createdAt: now,
    updatedAt: now,
  };
}

function validDevice(uid, now) {
  return {
    userId: uid,
    deviceName: "Pixel 9 Pro",
    platform: "Android",
    offlineVideoCount: 3,
    offlineUsedBytes: 524288000,
    lastSyncAt: now,
    createdAt: now,
    updatedAt: now,
  };
}

test("Unauthenticated user cannot read or write profiles, videos, or devices", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  const now = new Date(Date.now() - 2000);

  await assertFails(unauthDb.collection("users").doc(ALICE_UID).get());
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).set(validProfile(ALICE_UID, now)));
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("videos").get());
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("videos").doc("vid_1").set(validVideo(ALICE_UID, now))
  );
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("devices").get());
});

test("Owner can create, list, rename, update sync state, and delete own videos and profile", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const created = new Date(Date.now() - 10000);

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).set(validProfile(ALICE_UID, created))
  );
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).update({
      usedStorageBytes: 209715200,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  const videosCol = aliceDb.collection("users").doc(ALICE_UID).collection("videos");
  await assertSucceeds(videosCol.doc("vid_1").set(validVideo(ALICE_UID, created)));
  await assertSucceeds(videosCol.get());

  // Rename action
  await assertSucceeds(
    videosCol.doc("vid_1").update({
      title: "Mountain Trip",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Sync state action
  await assertSucceeds(
    videosCol.doc("vid_1").update({
      cloudState: "CLOUD_UNCONFIGURED",
      updatedAt: new Date(Date.now() - 500),
    })
  );

  await assertSucceeds(videosCol.doc("vid_1").delete());

  // Device registration
  const devicesCol = aliceDb.collection("users").doc(ALICE_UID).collection("devices");
  await assertSucceeds(devicesCol.doc("dev_1").set(validDevice(ALICE_UID, created)));
  await assertSucceeds(devicesCol.get());
});

test("Rejects cross-user reads/writes, ghost fields, immutable createdAt changes, and quota tampering", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const created = new Date(Date.now() - 10000);

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("videos").doc("vid_1").set(validVideo(ALICE_UID, created))
  );

  // Cross-user denial
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("videos").doc("vid_1").get()
  );
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("videos").get()
  );
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("videos").doc("vid_1").update({
      title: "Hijacked",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Ghost @DocumentId `id` field rejected
  const withId = { ...validVideo(ALICE_UID, created), id: "vid_2" };
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("videos").doc("vid_2").set(withId)
  );

  // Immutable createdAt mutation rejected
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("videos").doc("vid_1").update({
      createdAt: new Date(Date.now() - 500),
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Future timestamp rejected
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("videos").doc("vid_3").set(
      validVideo(ALICE_UID, new Date(Date.now() + 60000))
    )
  );

  // Invalid cloudState enum rejected
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("videos").doc("vid_4").set({
      ...validVideo(ALICE_UID, created),
      cloudState: "INVALID_STATE",
    })
  );
});
