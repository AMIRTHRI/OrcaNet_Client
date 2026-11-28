const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ADMIN_UID = "admin_001";
const ADMIN_EMAIL = "amireztaheri@gmail.com";
const ALICE_UID = "alice_123";
const ALICE_EMAIL = "alice@example.com";
const BOB_UID = "bob_456";
const BOB_EMAIL = "bob@example.com";

const [emulatorHost, emulatorPortStr] = (process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085").split(":");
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

test("Unauthenticated user cannot read or write any collection", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  const past = new Date(Date.now() - 2000);
  await assertFails(unauthDb.collection("users").get());
  await assertFails(unauthDb.collection("email_grants").get());
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("synced_profiles").get());
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("synced_profiles").doc("node_1").set({
      userId: ALICE_UID,
      name: "Unauthorized",
      serverAddress: "1.1.1.1",
      serverPort: 443,
      protocol: "VLESS",
      transport: "WS",
      security: "TLS",
      rawShareLink: "vless://uuid@1.1.1.1:443",
      favorite: false,
      countryCode: "US",
      sortOrder: 0,
      createdAt: past,
      updatedAt: past,
    })
  );
});

test("UserAccount: owner CRUD succeeds; regular user cannot list /users; verified admin can list /users", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID, { email: ALICE_EMAIL, email_verified: true }).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID, { email: BOB_EMAIL, email_verified: true }).firestore();
  const spoofedAdminDb = testEnv.authenticatedContext("spoof_1", { email: ADMIN_EMAIL, email_verified: false }).firestore();
  const adminDb = testEnv.authenticatedContext(ADMIN_UID, { email: ADMIN_EMAIL, email_verified: true }).firestore();
  const created = new Date(Date.now() - 10000);

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      displayName: "Alice",
      email: ALICE_EMAIL,
      lastSyncedAt: created,
      createdAt: created,
      updatedAt: created,
    })
  );

  // Regular user cannot list all users (PII protection) or read Bob/Alice across users
  await assertFails(bobDb.collection("users").get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).get());

  // Unverified admin email spoof blocked!
  await assertFails(spoofedAdminDb.collection("users").get());

  // Verified admin can list and inspect users
  await assertSucceeds(adminDb.collection("users").get());
  await assertSucceeds(adminDb.collection("users").doc(ALICE_UID).get());
});

test("Admin can push server profile and subscription directly to a user; user keeps full own CRUD; Bob blocked", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID, { email: ALICE_EMAIL, email_verified: true }).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID, { email: BOB_EMAIL, email_verified: true }).firestore();
  const adminDb = testEnv.authenticatedContext(ADMIN_UID, { email: ADMIN_EMAIL, email_verified: true }).firestore();
  const created = new Date(Date.now() - 10000);

  // Admin pushes a VLESS server directly into Alice's synced_profiles
  await assertSucceeds(
    adminDb.collection("users").doc(ALICE_UID).collection("synced_profiles").doc("admin_push_1").set({
      userId: ALICE_UID,
      name: "VIP Germany",
      serverAddress: "de.example.com",
      serverPort: 443,
      protocol: "VLESS",
      transport: "WS",
      security: "TLS",
      rawShareLink: "vless://uuid@de.example.com:443?security=tls#VIP",
      favorite: false,
      countryCode: "DE",
      sortOrder: 0,
      createdAt: created,
      updatedAt: created,
    })
  );

  // Admin pushes a subscription directly into Alice's synced_subscriptions
  await assertSucceeds(
    adminDb.collection("users").doc(ALICE_UID).collection("synced_subscriptions").doc("admin_sub_1").set({
      userId: ALICE_UID,
      name: "VIP Feed",
      url: "https://panel.example.com/sub/alice",
      enabled: true,
      autoUpdate: true,
      createdAt: created,
      updatedAt: created,
    })
  );

  // Alice adds her own server alongside Admin's
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("synced_profiles").doc("alice_own_1").set({
      userId: ALICE_UID,
      name: "My Own Node",
      serverAddress: "nl.example.com",
      serverPort: 443,
      protocol: "TROJAN",
      transport: "TCP",
      security: "TLS",
      rawShareLink: "trojan://pass@nl.example.com:443#Mine",
      favorite: true,
      countryCode: "NL",
      sortOrder: 1,
      createdAt: created,
      updatedAt: created,
    })
  );

  // Alice lists her synced profiles
  await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).collection("synced_profiles").get());

  // Bob cannot read or touch Alice's servers
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("synced_profiles").get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("synced_profiles").doc("admin_push_1").delete());
});

test("EmailGrants: Admin creates grant for email; recipient claims cleanly; spoofed/other users blocked", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID, { email: ALICE_EMAIL, email_verified: true }).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID, { email: BOB_EMAIL, email_verified: true }).firestore();
  const spoofAliceDb = testEnv.authenticatedContext("spoof_alice", { email: ALICE_EMAIL, email_verified: false }).firestore();
  const adminDb = testEnv.authenticatedContext(ADMIN_UID, { email: ADMIN_EMAIL, email_verified: true }).firestore();
  const created = new Date(Date.now() - 10000);

  // Regular user cannot create email grant
  await assertFails(
    aliceDb.collection("email_grants").doc("g_unauth").set({
      targetEmail: ALICE_EMAIL,
      grantType: "SUBSCRIPTION",
      title: "Self Grant",
      payload: "https://sub.example.com",
      createdByUid: ALICE_UID,
      createdByEmail: ALICE_EMAIL,
      claimed: false,
      createdAt: created,
      updatedAt: created,
    })
  );

  // Admin creates email grant for Alice
  await assertSucceeds(
    adminDb.collection("email_grants").doc("g_1").set({
      targetEmail: ALICE_EMAIL,
      grantType: "SUBSCRIPTION",
      title: "Pro Sub",
      payload: "https://sub.example.com/alice",
      createdByUid: ADMIN_UID,
      createdByEmail: ADMIN_EMAIL,
      claimed: false,
      createdAt: created,
      updatedAt: created,
    })
  );

  // Alice queries her own grants cleanly with matching filter
  await assertSucceeds(
    aliceDb.collection("email_grants").where("targetEmail", "==", ALICE_EMAIL).get()
  );

  // Unverified email spoof or Bob query/read blocked
  await assertFails(spoofAliceDb.collection("email_grants").where("targetEmail", "==", ALICE_EMAIL).get());
  await assertFails(bobDb.collection("email_grants").where("targetEmail", "==", ALICE_EMAIL).get());
  await assertFails(aliceDb.collection("email_grants").get()); // unfiltered list denied for non-admin

  // Alice can mark her grant as claimed (and cannot alter payload)
  await assertSucceeds(
    aliceDb.collection("email_grants").doc("g_1").update({
      claimed: true,
      claimedByUid: ALICE_UID,
      updatedAt: new Date(Date.now() - 1000),
    })
  );
  await assertFails(
    aliceDb.collection("email_grants").doc("g_1").update({
      claimed: true,
      claimedByUid: ALICE_UID,
      payload: "https://evil.example.com",
      updatedAt: new Date(Date.now() - 500),
    })
  );
});

test("Admin panels & settings: strictly Admin-only; non-admins and unauthenticated blocked", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  const aliceDb = testEnv.authenticatedContext(ALICE_UID, { email: ALICE_EMAIL, email_verified: true }).firestore();
  const adminDb = testEnv.authenticatedContext(ADMIN_UID, { email: ADMIN_EMAIL, email_verified: true }).firestore();
  const created = new Date(Date.now() - 5000);

  await assertSucceeds(
    adminDb.collection("admin_panels").doc("panel_1").set({
      name: "Main PasarGuard",
      panelType: "PASARGUARD",
      baseUrl: "https://panel.example.com:8000",
      authMode: "PASSWORD",
      username: "admin",
      secret: "placeholder",
      createdAt: created,
      updatedAt: created,
    })
  );

  await assertSucceeds(
    adminDb.collection("admin_settings").doc("telegram_bot").set({
      botToken: "placeholder_token",
      adminChatIds: "12345",
      autoPollingEnabled: false,
      notifyOnProvision: true,
      updatedAt: created,
    })
  );

  await assertFails(aliceDb.collection("admin_panels").get());
  await assertFails(aliceDb.collection("admin_panels").doc("panel_1").get());
  await assertFails(aliceDb.collection("admin_settings").doc("telegram_bot").get());
  await assertFails(unauthDb.collection("admin_panels").get());
});

test("Licenses: Admin creates/lists/revokes; signed-in user redeems within maxDevices; tampering or exceeding limit fails", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID, { email: ALICE_EMAIL, email_verified: true }).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID, { email: BOB_EMAIL, email_verified: true }).firestore();
  const adminDb = testEnv.authenticatedContext(ADMIN_UID, { email: ADMIN_EMAIL, email_verified: true }).firestore();
  const created = new Date(Date.now() - 5000);

  await assertFails(aliceDb.collection("licenses").get());

  await assertSucceeds(
    adminDb.collection("licenses").doc("ORCA-1234-ABCD").set({
      code: "ORCA-1234-ABCD",
      title: "VIP 50GB",
      grantType: "SUBSCRIPTION",
      payload: "https://sub.example.com/u1",
      trafficLimitBytes: 53687091200,
      durationDays: 30,
      expireAtMs: Date.now() + 86400000 * 30,
      maxDevices: 1,
      boundDeviceIds: [],
      claimedByUids: [],
      revoked: false,
      createdByUid: ADMIN_UID,
      createdByEmail: ADMIN_EMAIL,
      createdAt: created,
      updatedAt: created,
    })
  );

  // Alice redeems license cleanly with 1 device
  await assertSucceeds(
    aliceDb.collection("licenses").doc("ORCA-1234-ABCD").update({
      boundDeviceIds: ["dev_alice"],
      claimedByUids: [ALICE_UID],
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Alice cannot alter trafficLimitBytes or maxDevices
  await assertFails(
    aliceDb.collection("licenses").doc("ORCA-1234-ABCD").update({
      maxDevices: 9,
      boundDeviceIds: ["dev_alice", "dev_2"],
      claimedByUids: [ALICE_UID],
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Bob exceeding maxDevices=1 fails
  await assertFails(
    bobDb.collection("licenses").doc("ORCA-1234-ABCD").update({
      boundDeviceIds: ["dev_alice", "dev_bob"],
      claimedByUids: [ALICE_UID, BOB_UID],
      updatedAt: new Date(Date.now() - 500),
    })
  );
});

test("Multi-Admin: primary admin can add/remove delegated admin email; delegated admin gains admin powers; primary admin protected", async () => {
  const adminDb = testEnv.authenticatedContext(ADMIN_UID, { email: ADMIN_EMAIL, email_verified: true }).firestore();
  const aliceDb = testEnv.authenticatedContext(ALICE_UID, { email: ALICE_EMAIL, email_verified: true }).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID, { email: BOB_EMAIL, email_verified: true }).firestore();
  const created = new Date(Date.now() - 5000);

  // Before promotion, Alice cannot list users or add herself to admin_emails
  await assertFails(aliceDb.collection("users").get());
  await assertSucceeds(aliceDb.collection("admin_emails").doc(ALICE_EMAIL).get()); // returns non-existent cleanly
  await assertFails(bobDb.collection("admin_emails").doc(ALICE_EMAIL).get());
  await assertFails(
    aliceDb.collection("admin_emails").doc(ALICE_EMAIL).set({
      email: ALICE_EMAIL,
      role: "ADMIN",
      addedByUid: ALICE_UID,
      addedByEmail: ALICE_EMAIL,
      createdAt: created,
      updatedAt: created,
    })
  );

  // Primary admin promotes Alice via admin_emails
  await assertSucceeds(
    adminDb.collection("admin_emails").doc(ALICE_EMAIL).set({
      email: ALICE_EMAIL,
      role: "ADMIN",
      addedByUid: ADMIN_UID,
      addedByEmail: ADMIN_EMAIL,
      createdAt: created,
      updatedAt: created,
    })
  );

  // Alice now has full admin privileges
  await assertSucceeds(aliceDb.collection("users").get());
  await assertSucceeds(aliceDb.collection("admin_emails").get());
  await assertSucceeds(
    aliceDb.collection("admin_panels").doc("panel_delegated").set({
      name: "Delegated Panel",
      panelType: "PASARGUARD",
      baseUrl: "https://panel.example.com:8000",
      authMode: "PASSWORD",
      username: "admin2",
      secret: "secret",
      createdAt: created,
      updatedAt: created,
    })
  );

  // Even a delegated admin cannot delete the primary root admin email
  await assertFails(aliceDb.collection("admin_emails").doc(ADMIN_EMAIL).delete());

  // Primary admin revokes Alice's admin access
  await assertSucceeds(adminDb.collection("admin_emails").doc(ALICE_EMAIL).delete());
  await assertFails(aliceDb.collection("users").get());
});


