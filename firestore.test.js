const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_student_1";
const BOB_UID = "bob_student_2";
const FACULTY_UID = "prof_sharma_3";
const ADMIN_EMAIL = "livewithhariom@gmail.com";

const [emulatorHost, emulatorPortStr] = (process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085").split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

function tsPast(ms = 2000) {
  return new Date(Date.now() - ms);
}

function validUserPayload(uid, username, accountType = "STUDENT") {
  const t = tsPast(5000);
  return {
    userId: uid,
    username,
    realName: "Alice Verma",
    email: `${username}@gmail.com`,
    collegeEmail: `${username}@mitsgwalior.in`,
    collegeEmailVerified: true,
    accountType,
    collegeId: "mits_gwalior",
    collegeName: "Madhav Institute of Technology and Science",
    branch: "Computer Science",
    department: "CSE",
    semester: "Sem 6",
    enrollmentNumber: accountType === "STUDENT" ? "0901CS231042" : "",
    facultyDesignation: accountType === "FACULTY" ? "Assistant Professor" : "",
    verificationStatus: "VERIFIED",
    showRealName: false,
    bio: "Building cool systems",
    onlineVisibility: "EVERYONE",
    readReceiptsEnabled: true,
    profileVisibility: "CAMPUS",
    connectionPrivacy: "EVERYONE",
    statusPrivacy: "CONNECTIONS_AND_BRANCH",
    notifyDm: true,
    notifyGroups: true,
    notifyStatuses: true,
    notifyConnections: true,
    notifyAnnouncements: true,
    notifyPreviews: true,
    role: "USER",
    accountSuspended: false,
    createdAt: t,
    updatedAt: t,
  };
}

function validDirectoryPayload(uid, username, accountType = "STUDENT") {
  const t = tsPast(5000);
  return {
    userId: uid,
    username,
    usernameLower: username.toLowerCase(),
    visibleName: "",
    showRealName: false,
    accountType,
    collegeId: "mits_gwalior",
    collegeName: "Madhav Institute of Technology and Science",
    branch: "Computer Science",
    department: "CSE",
    semester: "Sem 6",
    facultyDesignation: accountType === "FACULTY" ? "Assistant Professor" : "",
    enrollmentLookupHash: "abc123hash",
    verificationStatus: "VERIFIED",
    bio: "Building cool systems",
    onlineNow: true,
    onlineVisibility: "EVERYONE",
    readReceiptsEnabled: true,
    profileVisibility: "CAMPUS",
    connectionPrivacy: "EVERYONE",
    accountSuspended: false,
    createdAt: t,
    updatedAt: t,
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

test("Unauthenticated users cannot read or write any CampusOne collection", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).get());
  await assertFails(unauthDb.collection("directory_profiles").where("collegeId", "==", "mits_gwalior").get());
  await assertFails(unauthDb.collection("conversations").where("participantUids", "array-contains", ALICE_UID).get());
  await assertFails(unauthDb.collection("groups").where("collegeId", "==", "mits_gwalior").get());
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).set(validUserPayload(ALICE_UID, "alice_cs")));
});

test("User registration prevents self-escalation to ADMIN or ADMIN_VERIFIED and isolates PII", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();

  // Self-granting ADMIN fails
  const adminAttempt = validUserPayload(ALICE_UID, "alice_cs");
  adminAttempt.role = "ADMIN";
  await assertFails(aliceDb.collection("users").doc(ALICE_UID).set(adminAttempt));

  // Self-granting ADMIN_VERIFIED fails
  const verifiedAttempt = validUserPayload(ALICE_UID, "alice_cs");
  verifiedAttempt.verificationStatus = "ADMIN_VERIFIED";
  await assertFails(aliceDb.collection("users").doc(ALICE_UID).set(verifiedAttempt));

  // Valid user creation & directory profile creation succeed
  await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).set(validUserPayload(ALICE_UID, "alice_cs")));
  await assertSucceeds(aliceDb.collection("directory_profiles").doc(ALICE_UID).set(validDirectoryPayload(ALICE_UID, "alice_cs")));

  // Bob cannot read Alice's private PII doc, nor list users
  await assertFails(bobDb.collection("users").doc(ALICE_UID).get());
  await assertFails(bobDb.collection("users").get());

  // Bob can query college directory with required filters, but unfiltered fails
  await assertSucceeds(
    bobDb.collection("directory_profiles")
      .where("collegeId", "==", "mits_gwalior")
      .where("accountSuspended", "==", false)
      .get()
  );
  await assertFails(bobDb.collection("directory_profiles").get());

  // Alice cannot elevate role in partial update or inject ghost field
  await assertFails(aliceDb.collection("users").doc(ALICE_UID).update({ role: "ADMIN", updatedAt: tsPast(1000) }));
  await assertFails(aliceDb.collection("users").doc(ALICE_UID).update({ ghostField: true, updatedAt: tsPast(1000) }));
  await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).update({ showRealName: true, updatedAt: tsPast(1000) }));
});

test("Connection requests enforce participant checks and state transitions", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const facultyDb = testEnv.authenticatedContext(FACULTY_UID).firestore();
  const t = tsPast(3000);
  const reqId = `${ALICE_UID}_${BOB_UID}`;

  await assertSucceeds(
    aliceDb.collection("connection_requests").doc(reqId).set({
      fromUid: ALICE_UID,
      fromUsername: "alice_cs",
      fromAccountType: "STUDENT",
      fromBranch: "Computer Science",
      toUid: BOB_UID,
      toUsername: "bob_it",
      toAccountType: "STUDENT",
      toBranch: "Information Technology",
      collegeId: "mits_gwalior",
      participantUids: [ALICE_UID, BOB_UID],
      status: "PENDING",
      createdAt: t,
      updatedAt: t,
    })
  );

  // Third party cannot read or accept
  await assertFails(facultyDb.collection("connection_requests").doc(reqId).get());
  await assertFails(facultyDb.collection("connection_requests").doc(reqId).update({ status: "ACCEPTED", updatedAt: tsPast(1000) }));

  // Alice cannot self-accept her own outgoing request
  await assertFails(aliceDb.collection("connection_requests").doc(reqId).update({ status: "ACCEPTED", updatedAt: tsPast(1000) }));

  // Bob can accept
  await assertSucceeds(bobDb.collection("connection_requests").doc(reqId).update({ status: "ACCEPTED", updatedAt: tsPast(1000) }));

  // Scoped list query succeeds; unfiltered fails
  await assertSucceeds(aliceDb.collection("connection_requests").where("participantUids", "array-contains", ALICE_UID).get());
  await assertFails(aliceDb.collection("connection_requests").get());
});

test("Conversations and private messages isolate participants", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const facultyDb = testEnv.authenticatedContext(FACULTY_UID).firestore();
  const t = tsPast(4000);
  const convId = `dm_${ALICE_UID}_${BOB_UID}`;

  await assertSucceeds(
    aliceDb.collection("conversations").doc(convId).set({
      participantUids: [ALICE_UID, BOB_UID],
      participantNames: { [ALICE_UID]: "alice_cs", [BOB_UID]: "bob_it" },
      participantTypes: { [ALICE_UID]: "STUDENT", [BOB_UID]: "STUDENT" },
      collegeId: "mits_gwalior",
      lastMessageText: "",
      lastMessageSenderUid: ALICE_UID,
      lastMessageType: "TEXT",
      lastMessageAt: t,
      pinnedBy: [],
      archivedBy: [],
      mutedBy: [],
      deletedBy: [],
      typingUids: [],
      unreadCounts: { [ALICE_UID]: 0, [BOB_UID]: 0 },
      createdAt: t,
      updatedAt: t,
    })
  );

  await assertSucceeds(
    aliceDb.collection("conversations").doc(convId).collection("messages").doc("msg_1").set({
      conversationId: convId,
      senderUid: ALICE_UID,
      senderUsername: "alice_cs",
      participantUids: [ALICE_UID, BOB_UID],
      text: "Hey Bob, notes for OS?",
      messageType: "TEXT",
      reactions: {},
      readBy: [ALICE_UID],
      deliveredTo: [ALICE_UID],
      editedFlag: false,
      deletedFlag: false,
      deletedForUids: [],
      createdAt: t,
      updatedAt: t,
    })
  );

  // Bob can query messages and mark read / react; third party cannot read
  await assertSucceeds(
    bobDb.collection("conversations").doc(convId).collection("messages")
      .where("participantUids", "array-contains", BOB_UID)
      .get()
  );
  await assertSucceeds(
    bobDb.collection("conversations").doc(convId).collection("messages").doc("msg_1")
      .update({ readBy: [ALICE_UID, BOB_UID], reactions: { [BOB_UID]: "👍" }, updatedAt: tsPast(1000) })
  );
  await assertFails(
    bobDb.collection("conversations").doc(convId).collection("messages").doc("msg_1")
      .update({ text: "Tampered text", updatedAt: tsPast(1000) })
  );
  await assertFails(
    facultyDb.collection("conversations").doc(convId).collection("messages").doc("msg_1").get()
  );
  await assertFails(
    facultyDb.collection("conversations").doc(convId).collection("messages").get()
  );
});

test("Statuses enforce official announcement role and groups restrict messages to members", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const facultyDb = testEnv.authenticatedContext(FACULTY_UID).firestore();
  const t = tsPast(4000);
  const exp = new Date(Date.now() + 86400000);

  await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).set(validUserPayload(ALICE_UID, "alice_cs", "STUDENT")));
  await assertSucceeds(facultyDb.collection("users").doc(FACULTY_UID).set(validUserPayload(FACULTY_UID, "prof_sharma", "FACULTY")));

  // Student cannot forge OFFICIAL_ANNOUNCEMENT even if passing authorAccountType=FACULTY
  await assertFails(
    aliceDb.collection("statuses").doc("st_spoof").set({
      authorUid: ALICE_UID,
      authorUsername: "alice_cs",
      authorAccountType: "FACULTY",
      collegeId: "mits_gwalior",
      branch: "Computer Science",
      audience: "CENTRAL",
      announcementKind: "OFFICIAL_ANNOUNCEMENT",
      mediaType: "TEXT",
      text: "Fake holiday",
      backgroundColorHex: "#1D63ED",
      viewerCount: 0,
      expiresAt: exp,
      createdAt: t,
      updatedAt: t,
    })
  );

  // Faculty can post OFFICIAL_ANNOUNCEMENT
  await assertSucceeds(
    facultyDb.collection("statuses").doc("st_official").set({
      authorUid: FACULTY_UID,
      authorUsername: "prof_sharma",
      authorAccountType: "FACULTY",
      collegeId: "mits_gwalior",
      branch: "Computer Science",
      audience: "CENTRAL",
      announcementKind: "OFFICIAL_ANNOUNCEMENT",
      mediaType: "TEXT",
      text: "Mid-semester lab schedule updated.",
      backgroundColorHex: "#0B2545",
      viewerCount: 0,
      expiresAt: exp,
      createdAt: t,
      updatedAt: t,
    })
  );

  // Private group creation and member-only messages
  await assertSucceeds(
    aliceDb.collection("groups").doc("grp_1").set({
      name: "CSE Research Lab",
      description: "Systems & AI research",
      category: "Academic",
      collegeId: "mits_gwalior",
      branchRestriction: "Computer Science",
      departmentRestriction: "CSE",
      semesterRestriction: "Sem 6",
      subject: "Operating Systems",
      privacy: "PRIVATE",
      joinPolicy: "APPROVAL_REQUIRED",
      creatorUid: ALICE_UID,
      adminUids: [ALICE_UID],
      memberUids: [ALICE_UID],
      pendingRequestUids: [],
      invitedUids: [],
      memberCount: 1,
      lastMessageText: "",
      createdAt: t,
      updatedAt: t,
    })
  );

  // Non-member Bob cannot directly add himself to memberUids of a PRIVATE group
  await assertFails(
    bobDb.collection("groups").doc("grp_1").update({
      memberUids: [ALICE_UID, BOB_UID],
      memberCount: 2,
      updatedAt: tsPast(1000),
    })
  );

  // Non-member Bob can request to join
  await assertSucceeds(
    bobDb.collection("groups").doc("grp_1").update({
      pendingRequestUids: [BOB_UID],
      updatedAt: tsPast(1000),
    })
  );

  // Non-member Bob cannot post a message in grp_1
  await assertFails(
    bobDb.collection("groups").doc("grp_1").collection("messages").doc("gm_1").set({
      groupId: "grp_1",
      senderUid: BOB_UID,
      senderUsername: "bob_it",
      memberUids: [ALICE_UID],
      text: "Intruder",
      messageType: "TEXT",
      reactions: {},
      readBy: [BOB_UID],
      createdAt: t,
      updatedAt: t,
    })
  );
});

test("Admin bootstrapping allows verified admin email to manage colleges and audit logs", async () => {
  const adminDb = testEnv.authenticatedContext("admin_1", { email: ADMIN_EMAIL, email_verified: true }).firestore();
  const aliceDb = testEnv.authenticatedContext(ALICE_UID, { email: "alice@mitsgwalior.in", email_verified: true }).firestore();
  const spoofAdminDb = testEnv.authenticatedContext("spoof_1", { email: ADMIN_EMAIL, email_verified: false }).firestore();
  const t = tsPast(2000);

  // Unverified email spoof fails
  await assertFails(
    spoofAdminDb.collection("colleges").doc("mits_gwalior").set({
      name: "Madhav Institute of Technology and Science",
      shortName: "MITS",
      domains: ["mitsgwalior.in"],
      branches: ["CSE", "IT", "ECE"],
      departments: ["Computer Science", "Information Technology"],
      createdAt: t,
    })
  );

  // Regular user fails
  await assertFails(
    aliceDb.collection("colleges").doc("mits_gwalior").set({
      name: "MITS",
      shortName: "MITS",
      domains: ["mitsgwalior.in"],
      branches: ["CSE"],
      departments: ["CSE"],
      createdAt: t,
    })
  );

  // Verified admin succeeds
  await assertSucceeds(
    adminDb.collection("colleges").doc("mits_gwalior").set({
      name: "Madhav Institute of Technology and Science",
      shortName: "MITS",
      domains: ["mitsgwalior.in", "mitsgwl.ac.in"],
      branches: ["CSE", "IT", "ECE"],
      departments: ["Computer Science", "Information Technology"],
      createdAt: t,
    })
  );

  // Any signed-in user can list the approved colleges catalog
  await assertSucceeds(aliceDb.collection("colleges").get());

  // Signed-in users can query statuses and groups scoped by collegeId
  await assertSucceeds(aliceDb.collection("statuses").where("collegeId", "==", "mits_gwalior").get());
  await assertSucceeds(aliceDb.collection("groups").where("collegeId", "==", "mits_gwalior").get());

  await assertSucceeds(
    adminDb.collection("audit_logs").doc("log_1").set({
      adminUid: "admin_1",
      adminEmail: ADMIN_EMAIL,
      action: "CREATE_COLLEGE",
      targetId: "mits_gwalior",
      details: "Seeded MITS",
      createdAt: t,
    })
  );
});
