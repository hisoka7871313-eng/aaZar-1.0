const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_aazar_123";
const BOB_UID = "bob_other_456";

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

test("Unauthenticated user cannot read or write profile, memories, or chatMessages", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  const past = new Date(Date.now() - 2000);

  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("profile").doc("preferences").get()
  );
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("memories").get()
  );
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("chatMessages").doc("msg_1").set({
      userId: ALICE_UID,
      role: "user",
      text: "Hallo",
      createdAt: past,
    })
  );
});

test("Authenticated owner: valid profile create and partial update succeed; ghost/spoofed writes fail", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const created = new Date(Date.now() - 10000);
  const ref = aliceDb.collection("users").doc(ALICE_UID).collection("profile").doc("preferences");

  await assertSucceeds(
    ref.set({
      userId: ALICE_UID,
      displayName: "Alex",
      assistantTone: "FREUNDLICH_SCHLAU",
      customInstructions: "Antworte locker und direkt.",
      noiseFilterLevel: 2,
      preferredModel: "gemini-3.8-flash",
      createdAt: created,
      updatedAt: created,
    })
  );

  // Partial update preserving createdAt and userId
  await assertSucceeds(
    ref.update({
      assistantTone: "DIREKT_EFFIZIENT",
      noiseFilterLevel: 3,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Reject immutable createdAt modification
  await assertFails(
    ref.update({
      createdAt: new Date(Date.now() - 500),
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Reject future timestamp (> request.time)
  await assertFails(
    ref.update({
      displayName: "Hack",
      updatedAt: new Date(Date.now() + 60000),
    })
  );

  // Reject shadow/ghost field or wrong profile doc id
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("profile").doc("other_doc").set({
      userId: ALICE_UID,
      displayName: "Alex",
      assistantTone: "FREUNDLICH_SCHLAU",
      customInstructions: "",
      noiseFilterLevel: 2,
      preferredModel: "gemini-3.8-flash",
      createdAt: created,
      updatedAt: created,
    })
  );
});

test("Authenticated owner: memories CRUD mirrors Kotlin model (no id field) and blocks cross-user/invalid writes", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const created = new Date(Date.now() - 8000);

  const memRef = aliceDb.collection("users").doc(ALICE_UID).collection("memories").doc("mem_1");
  await assertSucceeds(
    memRef.set({
      userId: ALICE_UID,
      content: "Ich trinke morgens gern schwarzen Kaffee.",
      category: "VORLIEBE",
      importance: 4,
      pinned: true,
      createdAt: created,
      updatedAt: created,
    })
  );

  await assertSucceeds(
    memRef.update({
      pinned: false,
      importance: 5,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Empty list & populated list query work
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("memories").orderBy("createdAt", "desc").get()
  );

  // Reject storing `@DocumentId` 'id' field in payload
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("memories").doc("mem_bad_id").set({
      id: "mem_bad_id",
      userId: ALICE_UID,
      content: "Invalid",
      category: "FAKT",
      importance: 3,
      pinned: false,
      createdAt: created,
      updatedAt: created,
    })
  );

  // Cross-user isolation
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("memories").get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("memories").doc("mem_1").delete());

  await assertSucceeds(memRef.delete());
});

test("Authenticated owner: chatMessages append with optional omitted thoughtSummary succeeds", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const created = new Date(Date.now() - 5000);

  // User turn (optional thoughtSummary omitted via filterValues { it != null })
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("chatMessages").doc("msg_u1").set({
      userId: ALICE_UID,
      role: "user",
      text: "Kannst du mir morgen früh helfen?",
      createdAt: created,
    })
  );

  // Model turn with thoughtSummary
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("chatMessages").doc("msg_m1").set({
      userId: ALICE_UID,
      role: "model",
      text: "Klar! Soll ich direkt einen Wecker stellen?",
      thoughtSummary: "Nutzer plant für morgen früh; proaktiv Wecker anbieten.",
      createdAt: new Date(Date.now() - 2000),
    })
  );

  // Explicit null thoughtSummary must fail (matches Kotlin filterValues { it != null })
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("chatMessages").doc("msg_bad_null").set({
      userId: ALICE_UID,
      role: "user",
      text: "Null check",
      thoughtSummary: null,
      createdAt: created,
    })
  );

  // Query ordered by createdAt
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("chatMessages").orderBy("createdAt", "asc").get()
  );
});
