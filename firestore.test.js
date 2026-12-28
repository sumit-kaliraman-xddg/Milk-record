const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_farmer_01";
const BOB_UID = "bob_farmer_02";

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

function sampleMilkRecord(ts) {
  return {
    dateKey: "2026-12-12",
    yearMonth: "2026-12",
    rateMultiplier: 0.93,
    morningEntries: [],
    eveningEntries: [{ litre: 4.5, fat: 95 }],
    morningLitres: 0,
    eveningLitres: 4.5,
    totalLitres: 4.5,
    morningAmount: 0,
    eveningAmount: 397.58,
    totalAmount: 397.58,
    createdAt: ts,
    updatedAt: ts,
  };
}

test("Unauthenticated users cannot read or write any collection", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  const now = new Date(Date.now() - 1000);

  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("milk_records").get()
  );
  await assertFails(
    unauthDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("milk_records")
      .doc("2026-12-12")
      .set(sampleMilkRecord(now))
  );
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("payments").get()
  );
  await assertFails(
    unauthDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("config")
      .doc("preferences")
      .get()
  );
});

test("Owner can create, list, update, and delete daily milk records", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const created = new Date(Date.now() - 5000);
  const recordRef = aliceDb
    .collection("users")
    .doc(ALICE_UID)
    .collection("milk_records")
    .doc("2026-12-12");

  // Empty list query succeeds
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("milk_records").get()
  );

  // Create valid milk record
  await assertSucceeds(recordRef.set(sampleMilkRecord(created)));

  // Partial update preserving createdAt, dateKey, yearMonth
  await assertSucceeds(
    recordRef.update({
      rateMultiplier: 0.95,
      morningEntries: [{ litre: 2.0, fat: 70 }],
      morningLitres: 2.0,
      totalLitres: 6.5,
      morningAmount: 133.0,
      totalAmount: 530.58,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Reject mutating immutable createdAt
  await assertFails(
    recordRef.update({
      createdAt: new Date(Date.now() - 500),
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Reject shadow ghost field
  await assertFails(
    recordRef.update({
      isAdmin: true,
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Reject @DocumentId "id" injected into body
  await assertFails(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("milk_records")
      .doc("2026-12-13")
      .set({
        ...sampleMilkRecord(created),
        id: "2026-12-13",
        dateKey: "2026-12-13",
      })
  );

  // Reject future timestamp
  await assertFails(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("milk_records")
      .doc("2026-12-14")
      .set({
        ...sampleMilkRecord(new Date(Date.now() + 60000)),
        dateKey: "2026-12-14",
      })
  );

  // Delete succeeds
  await assertSucceeds(recordRef.delete());
});

test("Cross-user access to milk_records, payments, and config is denied", async () => {
  const created = new Date(Date.now() - 5000);
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db
      .collection("users")
      .doc(BOB_UID)
      .collection("milk_records")
      .doc("2026-12-12")
      .set(sampleMilkRecord(created));
    await db
      .collection("users")
      .doc(BOB_UID)
      .collection("payments")
      .doc("pay_1")
      .set({
        dateKey: "2026-12-12",
        amount: 500,
        mode: "Cash",
        createdAt: created,
        updatedAt: created,
      });
  });

  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  await assertFails(
    aliceDb.collection("users").doc(BOB_UID).collection("milk_records").get()
  );
  await assertFails(
    aliceDb
      .collection("users")
      .doc(BOB_UID)
      .collection("milk_records")
      .doc("2026-12-12")
      .get()
  );
  await assertFails(
    aliceDb
      .collection("users")
      .doc(BOB_UID)
      .collection("payments")
      .doc("pay_1")
      .delete()
  );
});

test("Owner can manage payments and user settings with strict validation", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const created = new Date(Date.now() - 5000);

  // Valid payment with optional note omitted
  const payRef = aliceDb
    .collection("users")
    .doc(ALICE_UID)
    .collection("payments")
    .doc("pay_001");
  await assertSucceeds(
    payRef.set({
      dateKey: "2026-12-12",
      amount: 1200.5,
      mode: "UPI",
      createdAt: created,
      updatedAt: created,
    })
  );

  // Invalid payment mode rejected
  await assertFails(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("payments")
      .doc("pay_bad")
      .set({
        dateKey: "2026-12-12",
        amount: 500,
        mode: "Crypto",
        createdAt: created,
        updatedAt: created,
      })
  );

  // Zero amount payment rejected
  await assertFails(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("payments")
      .doc("pay_zero")
      .set({
        dateKey: "2026-12-12",
        amount: 0,
        mode: "Cash",
        createdAt: created,
        updatedAt: created,
      })
  );

  // Delete payment succeeds
  await assertSucceeds(payRef.delete());

  // Settings create and update
  const settingsRef = aliceDb
    .collection("users")
    .doc(ALICE_UID)
    .collection("config")
    .doc("preferences");
  await assertSucceeds(
    settingsRef.set({
      rateMultiplier: 0.93,
      dairyName: "Sumit Dairy",
      themeMode: "DARK",
      rateOverrides: [
        { startDate: "2026-12-10", endDate: "2026-12-12", rate: 0.9 },
      ],
      createdAt: created,
      updatedAt: created,
    })
  );
  await assertSucceeds(
    settingsRef.update({
      rateMultiplier: 0.93,
      themeMode: "LIGHT",
      rateOverrides: [
        { startDate: "2026-12-10", endDate: "2026-12-10", rate: 0.9 },
        { startDate: "2026-12-11", endDate: "2026-12-12", rate: 0.95 },
      ],
      updatedAt: new Date(Date.now() - 1000),
    })
  );
  // Invalid configId rejected
  await assertFails(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("config")
      .doc("other")
      .set({
        rateMultiplier: 0.93,
        themeMode: "DARK",
        createdAt: created,
        updatedAt: created,
      })
  );
});

test("app_config/release is read-only for authenticated users and denied to unauthenticated", async () => {
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx.firestore().collection("app_config").doc("release").set({
      latestVersionCode: 2,
      latestVersionName: "1.1",
      downloadUrl: "https://example.com/milk-record-v1.1.apk",
      releaseNotes: "Added morning & evening avg rates",
      forceUpdate: false,
    });
  });

  const unauthDb = testEnv.unauthenticatedContext().firestore();
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();

  // Unauthenticated denied
  await assertFails(unauthDb.collection("app_config").doc("release").get());
  await assertFails(unauthDb.collection("app_config").get());

  // Authenticated can get release doc only
  await assertSucceeds(aliceDb.collection("app_config").doc("release").get());
  await assertFails(aliceDb.collection("app_config").doc("other").get());
  await assertFails(aliceDb.collection("app_config").get());

  // Client writes/deletes denied
  await assertFails(
    aliceDb.collection("app_config").doc("release").set({
      latestVersionCode: 99,
      latestVersionName: "9.9",
      downloadUrl: "https://evil.example/app.apk",
    })
  );
  await assertFails(
    aliceDb.collection("app_config").doc("release").update({
      downloadUrl: "https://evil.example/app.apk",
    })
  );
  await assertFails(aliceDb.collection("app_config").doc("release").delete());
});
