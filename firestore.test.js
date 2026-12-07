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

function domainEmailFor(username, accountType = "STUDENT") {
  return accountType === "FACULTY"
    ? `${username}@mitsgwalior.in`
    : `${username}@mitsgwl.ac.in`;
}

function authClaimsFor(username, accountType = "STUDENT") {
  const email = domainEmailFor(username, accountType);
  return {
    email,
    email_verified: true,
    collegeEmail: email,
    collegeEmailVerified: true,
    domainRole: accountType,
    collegeId: "mits_gwalior",
  };
}

function validUserPayload(uid, username, accountType = "STUDENT") {
  const t = tsPast(5000);
  const collegeEmail = domainEmailFor(username, accountType);
  return {
    userId: uid,
    username,
    realName: "Alice Verma",
    fullName: "Alice Verma",
    email: collegeEmail,
    collegeEmail,
    collegeEmailVerified: true,
    emailVerified: true,
    accountType,
    collegeId: "mits_gwalior",
    collegeName: "Madhav Institute of Technology and Science",
    branch: "Computer Science",
    department: "CSE",
    semester: accountType === "STUDENT" ? "Sem 6" : "",
    enrollmentNumber: accountType === "STUDENT" ? "0901CS231042" : "",
    facultyId: accountType === "FACULTY" ? "FAC-1042" : "",
    facultyDesignation: accountType === "FACULTY" ? "Assistant Professor" : "",
    designation: accountType === "FACULTY" ? "Assistant Professor" : "",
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
    role: accountType,
    accountSuspended: false,
    createdAt: t,
    updatedAt: t,
  };
}

function validDirectoryPayload(uid, username, accountType = "STUDENT", overrides = {}) {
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
    emailLookupHash: "def456hash",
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
    ...overrides,
  };
}

function deterministicPairId(prefix, a, b) {
  return a <= b ? `${prefix}_${a}_${b}` : `${prefix}_${b}_${a}`;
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
  const aliceDb = testEnv.authenticatedContext(ALICE_UID, authClaimsFor("alice_cs", "STUDENT")).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID, authClaimsFor("bob_it", "STUDENT")).firestore();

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

test("Connection requests enforce participant checks, atomic mutual accept, and chat gating", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID, authClaimsFor("alice_cs", "STUDENT")).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID, authClaimsFor("bob_it", "STUDENT")).firestore();
  const facultyDb = testEnv.authenticatedContext(FACULTY_UID, authClaimsFor("prof_sharma", "FACULTY")).firestore();
  const t = tsPast(3000);
  const reqId = deterministicPairId("conn", ALICE_UID, BOB_UID);

  // Seed verified same-college directory profiles & empty connections docs
  await assertSucceeds(aliceDb.collection("directory_profiles").doc(ALICE_UID).set(validDirectoryPayload(ALICE_UID, "alice_cs")));
  await assertSucceeds(bobDb.collection("directory_profiles").doc(BOB_UID).set(validDirectoryPayload(BOB_UID, "bob_it", "STUDENT", { branch: "Information Technology", department: "IT" })));
  await assertSucceeds(facultyDb.collection("directory_profiles").doc(FACULTY_UID).set(validDirectoryPayload(FACULTY_UID, "prof_sharma", "FACULTY")));
  await assertSucceeds(aliceDb.collection("connections").doc(ALICE_UID).set({ userId: ALICE_UID, connectedUserIds: [], updatedAt: t }));
  await assertSucceeds(bobDb.collection("connections").doc(BOB_UID).set({ userId: BOB_UID, connectedUserIds: [], updatedAt: t }));

  // Forging a fake connection directly in connections/{uid} MUST FAIL
  await assertFails(
    aliceDb.collection("connections").doc(ALICE_UID).update({
      connectedUserIds: [BOB_UID],
      updatedAt: tsPast(1000),
    })
  );

  // Pre-creation deterministic doc existence check must succeed (not throw PERMISSION_DENIED)
  await assertSucceeds(aliceDb.collection("connection_requests").doc(reqId).get());

  // Alice sends request to Bob
  await assertSucceeds(
    aliceDb.collection("connection_requests").doc(reqId).set({
      fromUid: ALICE_UID,
      fromUsername: "alice_cs",
      fromAccountType: "STUDENT",
      fromDepartment: "CSE",
      fromBranch: "Computer Science",
      toUid: BOB_UID,
      toUsername: "bob_it",
      toAccountType: "STUDENT",
      toDepartment: "IT",
      toBranch: "Information Technology",
      collegeId: "mits_gwalior",
      participantUids: [ALICE_UID, BOB_UID],
      status: "PENDING",
      createdAt: t,
      updatedAt: t,
    })
  );

  // Notify Bob
  await assertSucceeds(
    aliceDb.collection("users").doc(BOB_UID).collection("notifications").doc("notif_req_1").set({
      userId: BOB_UID,
      type: "CONNECTION_REQUEST",
      title: "New Connection Request",
      body: "@alice_cs sent you a connection request.",
      actorUid: ALICE_UID,
      actorUsername: "alice_cs",
      targetId: reqId,
      readFlag: false,
      createdAt: t,
      updatedAt: t,
    })
  );

  // Pending request does NOT allow opening a private DM yet
  const convId = deterministicPairId("dm", ALICE_UID, BOB_UID);
  await assertFails(
    aliceDb.collection("conversations").doc(convId).set({
      participantUids: [ALICE_UID, BOB_UID],
      participantNames: { [ALICE_UID]: "alice_cs", [BOB_UID]: "bob_it" },
      participantTypes: { [ALICE_UID]: "STUDENT", [BOB_UID]: "STUDENT" },
      collegeId: "mits_gwalior",
      lastMessageText: "",
      lastMessageSenderUid: ALICE_UID,
      lastMessageType: "TEXT",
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

  // Third party cannot read or accept; Alice cannot self-accept
  await assertFails(facultyDb.collection("connection_requests").doc(reqId).get());
  await assertFails(facultyDb.collection("connection_requests").doc(reqId).update({ status: "ACCEPTED", updatedAt: tsPast(1000) }));
  await assertFails(aliceDb.collection("connection_requests").doc(reqId).update({ status: "ACCEPTED", updatedAt: tsPast(1000) }));

  // Bob accepts atomically in a transaction updating connection_requests + both connections docs
  const txTime = tsPast(1000);
  await assertSucceeds(
    bobDb.runTransaction(async (tx) => {
      const reqRef = bobDb.collection("connection_requests").doc(reqId);
      const bobConnRef = bobDb.collection("connections").doc(BOB_UID);
      const aliceConnRef = bobDb.collection("connections").doc(ALICE_UID);
      await tx.get(reqRef);
      await tx.get(bobConnRef);
      await tx.get(aliceConnRef);
      tx.update(reqRef, { status: "ACCEPTED", updatedAt: txTime });
      tx.set(bobConnRef, { userId: BOB_UID, connectedUserIds: [ALICE_UID], updatedAt: txTime });
      tx.set(aliceConnRef, { userId: ALICE_UID, connectedUserIds: [BOB_UID], updatedAt: txTime });
    })
  );

  // Bob notifies Alice about acceptance
  await assertSucceeds(
    bobDb.collection("users").doc(ALICE_UID).collection("notifications").doc("notif_acc_1").set({
      userId: ALICE_UID,
      type: "CONNECTION_ACCEPTED",
      title: "Connection Request Accepted",
      body: "@bob_it accepted your request!",
      actorUid: BOB_UID,
      actorUsername: "bob_it",
      targetId: reqId,
      readFlag: false,
      createdAt: txTime,
      updatedAt: txTime,
    })
  );

  // Scoped queries succeed; unfiltered fail
  await assertSucceeds(aliceDb.collection("connection_requests").where("participantUids", "array-contains", ALICE_UID).get());
  await assertSucceeds(aliceDb.collection("connections").doc(ALICE_UID).get());
  await assertSucceeds(bobDb.collection("connections").doc(BOB_UID).get());
  await assertFails(aliceDb.collection("connection_requests").get());
  await assertFails(aliceDb.collection("connections").get());

  // Now that they are connected, Alice can start a private DM and exchange messages
  await assertSucceeds(aliceDb.collection("conversations").doc(convId).get());
  await assertSucceeds(
    aliceDb.collection("conversations").doc(convId).set({
      participantUids: [ALICE_UID, BOB_UID],
      participantNames: { [ALICE_UID]: "alice_cs", [BOB_UID]: "bob_it" },
      participantTypes: { [ALICE_UID]: "STUDENT", [BOB_UID]: "STUDENT" },
      collegeId: "mits_gwalior",
      lastMessageText: "",
      lastMessageSenderUid: ALICE_UID,
      lastMessageType: "TEXT",
      pinnedBy: [],
      archivedBy: [],
      mutedBy: [],
      deletedBy: [],
      typingUids: [],
      unreadCounts: { [ALICE_UID]: 0, [BOB_UID]: 0 },
      createdAt: txTime,
      updatedAt: txTime,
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
      createdAt: txTime,
      updatedAt: txTime,
    })
  );

  // Bob can query messages and mark read / react; third party cannot read or spoof chat
  await assertSucceeds(
    bobDb.collection("conversations").doc(convId).collection("messages")
      .where("participantUids", "array-contains", BOB_UID)
      .get()
  );
  await assertSucceeds(
    bobDb.collection("conversations").doc(convId).collection("messages").doc("msg_1")
      .update({ readBy: [ALICE_UID, BOB_UID], reactions: { [BOB_UID]: "👍" }, updatedAt: tsPast(500) })
  );
  await assertFails(
    bobDb.collection("conversations").doc(convId).collection("messages").doc("msg_1")
      .update({ text: "Tampered text", updatedAt: tsPast(500) })
  );
  await assertFails(facultyDb.collection("conversations").doc(convId).collection("messages").doc("msg_1").get());
  await assertFails(facultyDb.collection("conversations").doc(convId).collection("messages").get());

  // Unconnected user (Faculty) cannot open DM with Alice
  const facConvId = deterministicPairId("dm", ALICE_UID, FACULTY_UID);
  await assertFails(
    facultyDb.collection("conversations").doc(facConvId).set({
      participantUids: [ALICE_UID, FACULTY_UID],
      participantNames: { [ALICE_UID]: "alice_cs", [FACULTY_UID]: "prof_sharma" },
      participantTypes: { [ALICE_UID]: "STUDENT", [FACULTY_UID]: "FACULTY" },
      collegeId: "mits_gwalior",
      lastMessageText: "",
      lastMessageSenderUid: FACULTY_UID,
      lastMessageType: "TEXT",
      pinnedBy: [],
      archivedBy: [],
      mutedBy: [],
      deletedBy: [],
      typingUids: [],
      unreadCounts: { [ALICE_UID]: 0, [FACULTY_UID]: 0 },
      createdAt: txTime,
      updatedAt: txTime,
    })
  );

  // Removing connection atomically clears request and both connections docs
  const rmTime = tsPast(200);
  await assertSucceeds(
    aliceDb.runTransaction(async (tx) => {
      const reqRef = aliceDb.collection("connection_requests").doc(reqId);
      const aliceConnRef = aliceDb.collection("connections").doc(ALICE_UID);
      const bobConnRef = aliceDb.collection("connections").doc(BOB_UID);
      await tx.get(reqRef);
      await tx.get(aliceConnRef);
      await tx.get(bobConnRef);
      tx.delete(reqRef);
      tx.update(aliceConnRef, { connectedUserIds: [], updatedAt: rmTime });
      tx.update(bobConnRef, { connectedUserIds: [], updatedAt: rmTime });
    })
  );

  // Sending new messages fails once disconnected
  await assertFails(
    aliceDb.collection("conversations").doc(convId).collection("messages").doc("msg_2").set({
      conversationId: convId,
      senderUid: ALICE_UID,
      senderUsername: "alice_cs",
      participantUids: [ALICE_UID, BOB_UID],
      text: "Should fail after disconnect",
      messageType: "TEXT",
      reactions: {},
      readBy: [ALICE_UID],
      deliveredTo: [ALICE_UID],
      editedFlag: false,
      deletedFlag: false,
      deletedForUids: [],
      createdAt: rmTime,
      updatedAt: rmTime,
    })
  );
});

test("Ignore workflow, college isolation, privacy rules, and blocking prevent unauthorized connections", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID, authClaimsFor("alice_cs", "STUDENT")).firestore();
  const facultyDb = testEnv.authenticatedContext(FACULTY_UID, authClaimsFor("prof_sharma", "FACULTY")).firestore();
  const outsiderUid = "outsider_other_college";
  const outsiderDb = testEnv.authenticatedContext(outsiderUid, authClaimsFor("other_college", "STUDENT")).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID, authClaimsFor("bob_private", "STUDENT")).firestore();
  const t = tsPast(3000);

  await assertSucceeds(aliceDb.collection("directory_profiles").doc(ALICE_UID).set(validDirectoryPayload(ALICE_UID, "alice_cs")));
  await assertSucceeds(facultyDb.collection("directory_profiles").doc(FACULTY_UID).set(validDirectoryPayload(FACULTY_UID, "prof_sharma", "FACULTY")));
  await assertSucceeds(
    outsiderDb.collection("directory_profiles").doc(outsiderUid).set(
      validDirectoryPayload(outsiderUid, "other_college", "STUDENT", { collegeId: "campusone_partner" })
    )
  );
  await assertSucceeds(
    bobDb.collection("directory_profiles").doc(BOB_UID).set(
      validDirectoryPayload(BOB_UID, "bob_private", "STUDENT", { connectionPrivacy: "NOBODY" })
    )
  );

  // Cross-college request MUST FAIL
  await assertFails(
    aliceDb.collection("connection_requests").doc(deterministicPairId("conn", ALICE_UID, outsiderUid)).set({
      fromUid: ALICE_UID,
      fromUsername: "alice_cs",
      fromAccountType: "STUDENT",
      fromDepartment: "CSE",
      fromBranch: "Computer Science",
      toUid: outsiderUid,
      toUsername: "other_college",
      toAccountType: "STUDENT",
      toDepartment: "CSE",
      toBranch: "Computer Science",
      collegeId: "mits_gwalior",
      participantUids: [ALICE_UID, outsiderUid].sort(),
      status: "PENDING",
      createdAt: t,
      updatedAt: t,
    })
  );

  // Respect receiver connectionPrivacy == NOBODY
  await assertFails(
    aliceDb.collection("connection_requests").doc(deterministicPairId("conn", ALICE_UID, BOB_UID)).set({
      fromUid: ALICE_UID,
      fromUsername: "alice_cs",
      fromAccountType: "STUDENT",
      fromDepartment: "CSE",
      fromBranch: "Computer Science",
      toUid: BOB_UID,
      toUsername: "bob_private",
      toAccountType: "STUDENT",
      toDepartment: "CSE",
      toBranch: "Computer Science",
      collegeId: "mits_gwalior",
      participantUids: [ALICE_UID, BOB_UID].sort(),
      status: "PENDING",
      createdAt: t,
      updatedAt: t,
    })
  );

  // Alice sends request to Faculty, Faculty ignores it -> no connections added, cannot chat
  const facReqId = deterministicPairId("conn", ALICE_UID, FACULTY_UID);
  await assertSucceeds(
    aliceDb.collection("connection_requests").doc(facReqId).set({
      fromUid: ALICE_UID,
      fromUsername: "alice_cs",
      fromAccountType: "STUDENT",
      fromDepartment: "CSE",
      fromBranch: "Computer Science",
      toUid: FACULTY_UID,
      toUsername: "prof_sharma",
      toAccountType: "FACULTY",
      toDepartment: "CSE",
      toBranch: "Computer Science",
      collegeId: "mits_gwalior",
      participantUids: [ALICE_UID, FACULTY_UID].sort(),
      status: "PENDING",
      createdAt: t,
      updatedAt: t,
    })
  );

  // Alice cannot ignore her own outgoing request; Faculty can ignore it
  await assertFails(aliceDb.collection("connection_requests").doc(facReqId).update({ status: "IGNORED", updatedAt: tsPast(1000) }));
  await assertSucceeds(facultyDb.collection("connection_requests").doc(facReqId).update({ status: "IGNORED", updatedAt: tsPast(1000) }));

  // Faculty cannot open/add connection after IGNORED
  await assertFails(
    facultyDb.collection("connections").doc(FACULTY_UID).set({
      userId: FACULTY_UID,
      connectedUserIds: [ALICE_UID],
      updatedAt: tsPast(900),
    })
  );

  // Blocked user cannot re-send a previously ignored request
  await assertSucceeds(
    facultyDb.collection("users").doc(FACULTY_UID).collection("blocked_users").doc(ALICE_UID).set({
      userId: FACULTY_UID,
      blockedUid: ALICE_UID,
      blockedUsername: "alice_cs",
      reason: "Spam",
      createdAt: tsPast(800),
    })
  );
  await assertFails(
    aliceDb.collection("connection_requests").doc(facReqId).update({
      fromUid: ALICE_UID,
      fromUsername: "alice_cs",
      fromAccountType: "STUDENT",
      fromDepartment: "CSE",
      fromBranch: "Computer Science",
      toUid: FACULTY_UID,
      toUsername: "prof_sharma",
      toAccountType: "FACULTY",
      toDepartment: "CSE",
      toBranch: "Computer Science",
      status: "PENDING",
      updatedAt: tsPast(500),
    })
  );
});

test("Statuses enforce official announcement role and groups restrict messages to members", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID, authClaimsFor("alice_cs", "STUDENT")).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID, authClaimsFor("bob_it", "STUDENT")).firestore();
  const facultyDb = testEnv.authenticatedContext(FACULTY_UID, authClaimsFor("prof_sharma", "FACULTY")).firestore();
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
      reactionCount: 0,
      clapCount: 0,
      fireCount: 0,
      heartCount: 0,
      graduationCount: 0,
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
      reactionCount: 0,
      clapCount: 0,
      fireCount: 0,
      heartCount: 0,
      graduationCount: 0,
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

  // Seed directory profile so Alice can query college-scoped statuses
  await assertSucceeds(
    aliceDb.collection("directory_profiles").doc(ALICE_UID).set(validDirectoryPayload(ALICE_UID, "alice_cs"))
  );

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

test("WhatsApp-style Status enforces unique views, single active reactions, owner analytics privacy, branch filtering, blocking, and expiry", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID, authClaimsFor("alice_cs", "STUDENT")).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID, authClaimsFor("bob_cs", "STUDENT")).firestore();
  const facultyDb = testEnv.authenticatedContext(FACULTY_UID, authClaimsFor("prof_sharma", "FACULTY")).firestore();
  const charlieItUid = "charlie_it_4";
  const charlieDb = testEnv.authenticatedContext(charlieItUid, authClaimsFor("charlie_it", "STUDENT")).firestore();
  const outsiderUid = "outsider_other_5";
  const outsiderDb = testEnv.authenticatedContext(outsiderUid, authClaimsFor("outsider_cpi", "STUDENT")).firestore();
  const t = tsPast(4000);
  const exp = new Date(Date.now() + 86400000);

  await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).set(validUserPayload(ALICE_UID, "alice_cs")));
  await assertSucceeds(bobDb.collection("users").doc(BOB_UID).set(validUserPayload(BOB_UID, "bob_cs")));
  await assertSucceeds(facultyDb.collection("users").doc(FACULTY_UID).set(validUserPayload(FACULTY_UID, "prof_sharma", "FACULTY")));
  await assertSucceeds(aliceDb.collection("directory_profiles").doc(ALICE_UID).set(validDirectoryPayload(ALICE_UID, "alice_cs")));
  await assertSucceeds(bobDb.collection("directory_profiles").doc(BOB_UID).set(validDirectoryPayload(BOB_UID, "bob_cs", "STUDENT", { department: "CSE", branch: "Computer Science" })));
  await assertSucceeds(facultyDb.collection("directory_profiles").doc(FACULTY_UID).set(validDirectoryPayload(FACULTY_UID, "prof_sharma", "FACULTY", { department: "CSE", branch: "Computer Science" })));
  await assertSucceeds(charlieDb.collection("directory_profiles").doc(charlieItUid).set(validDirectoryPayload(charlieItUid, "charlie_it", "STUDENT", { department: "IT", branch: "Information Technology" })));
  await assertSucceeds(outsiderDb.collection("directory_profiles").doc(outsiderUid).set(validDirectoryPayload(outsiderUid, "outsider_cpi", "STUDENT", { collegeId: "campusone_partner" })));

  // 1. Faculty posts a CENTRAL status (non-zero initial counters MUST FAIL)
  await assertFails(
    facultyDb.collection("statuses").doc("st_forged").set({
      authorUid: FACULTY_UID,
      authorUsername: "prof_sharma",
      authorAccountType: "FACULTY",
      collegeId: "mits_gwalior",
      branch: "Computer Science",
      audience: "CENTRAL",
      announcementKind: "FACULTY_PERSONAL",
      mediaType: "TEXT",
      text: "Hello campus",
      backgroundColorHex: "#1D63ED",
      viewerCount: 99,
      reactionCount: 0,
      clapCount: 0,
      fireCount: 0,
      heartCount: 0,
      graduationCount: 0,
      expiresAt: exp,
      createdAt: t,
      updatedAt: t,
    })
  );

  await assertSucceeds(
    facultyDb.collection("statuses").doc("st_central").set({
      authorUid: FACULTY_UID,
      authorUsername: "prof_sharma",
      authorAccountType: "FACULTY",
      collegeId: "mits_gwalior",
      branch: "Computer Science",
      audience: "CENTRAL",
      announcementKind: "FACULTY_PERSONAL",
      mediaType: "VIDEO_LINK",
      mediaUrl: "https://example.com/campus-fest.mp4",
      text: "TechFest kickoff!",
      backgroundColorHex: "#1D63ED",
      viewerCount: 0,
      reactionCount: 0,
      clapCount: 0,
      fireCount: 0,
      heartCount: 0,
      graduationCount: 0,
      expiresAt: exp,
      createdAt: t,
      updatedAt: t,
    })
  );

  // 2. Account A (Alice) & Account B (Bob) view status once via transaction -> viewerCount reaches 2
  const viewTxTime1 = tsPast(2000);
  await assertSucceeds(
    bobDb.runTransaction(async (tx) => {
      const viewRef = bobDb.collection("status_views").doc(`st_central_${BOB_UID}`);
      const stRef = bobDb.collection("statuses").doc("st_central");
      await tx.get(viewRef);
      const stSnap = await tx.get(stRef);
      tx.set(viewRef, {
        statusId: "st_central",
        authorUid: FACULTY_UID,
        viewerId: BOB_UID,
        viewerUsername: "bob_cs",
        viewerAccountType: "STUDENT",
        viewerDepartment: "CSE",
        viewerBranch: "Computer Science",
        viewedAt: viewTxTime1,
      });
      tx.update(stRef, {
        viewerCount: stSnap.data().viewerCount + 1,
        updatedAt: viewTxTime1,
      });
    })
  );

  // Duplicate view increment by Bob MUST FAIL
  await assertFails(
    bobDb.collection("statuses").doc("st_central").update({
      viewerCount: 2,
      updatedAt: tsPast(1500),
    })
  );

  // Account A (Alice) views status once
  await assertSucceeds(
    aliceDb.runTransaction(async (tx) => {
      const viewRef = aliceDb.collection("status_views").doc(`st_central_${ALICE_UID}`);
      const stRef = aliceDb.collection("statuses").doc("st_central");
      await tx.get(viewRef);
      const stSnap = await tx.get(stRef);
      tx.set(viewRef, {
        statusId: "st_central",
        authorUid: FACULTY_UID,
        viewerId: ALICE_UID,
        viewerUsername: "alice_cs",
        viewerAccountType: "STUDENT",
        viewerDepartment: "CSE",
        viewerBranch: "Computer Science",
        viewedAt: viewTxTime1,
      });
      tx.update(stRef, {
        viewerCount: stSnap.data().viewerCount + 1,
        updatedAt: viewTxTime1,
      });
    })
  );

  // 3. Reactions: Bob reacts HEART -> Alice reacts FIRE -> Bob changes to CLAP -> Bob removes CLAP
  const rTime1 = tsPast(1200);
  await assertSucceeds(
    bobDb.runTransaction(async (tx) => {
      const reactRef = bobDb.collection("status_reactions").doc(`st_central_${BOB_UID}`);
      const stRef = bobDb.collection("statuses").doc("st_central");
      await tx.get(reactRef);
      await tx.get(stRef);
      tx.set(reactRef, {
        statusId: "st_central",
        authorUid: FACULTY_UID,
        userId: BOB_UID,
        username: "bob_cs",
        reactionType: "HEART",
        createdAt: rTime1,
        updatedAt: rTime1,
      });
      tx.update(stRef, {
        reactionCount: 1,
        clapCount: 0,
        fireCount: 0,
        heartCount: 1,
        graduationCount: 0,
        updatedAt: rTime1,
      });
    })
  );

  // Alice reacts FIRE
  const rTime2 = tsPast(1000);
  await assertSucceeds(
    aliceDb.runTransaction(async (tx) => {
      const reactRef = aliceDb.collection("status_reactions").doc(`st_central_${ALICE_UID}`);
      const stRef = aliceDb.collection("statuses").doc("st_central");
      await tx.get(reactRef);
      const stSnap = await tx.get(stRef);
      tx.set(reactRef, {
        statusId: "st_central",
        authorUid: FACULTY_UID,
        userId: ALICE_UID,
        username: "alice_cs",
        reactionType: "FIRE",
        createdAt: rTime2,
        updatedAt: rTime2,
      });
      tx.update(stRef, {
        reactionCount: stSnap.data().reactionCount + 1,
        clapCount: 0,
        fireCount: stSnap.data().fireCount + 1,
        heartCount: stSnap.data().heartCount,
        graduationCount: 0,
        updatedAt: rTime2,
      });
    })
  );

  // Bob changes reaction HEART -> CLAP
  const rTime3 = tsPast(800);
  await assertSucceeds(
    bobDb.runTransaction(async (tx) => {
      const reactRef = bobDb.collection("status_reactions").doc(`st_central_${BOB_UID}`);
      const stRef = bobDb.collection("statuses").doc("st_central");
      await tx.get(reactRef);
      await tx.get(stRef);
      tx.update(reactRef, { reactionType: "CLAP", updatedAt: rTime3 });
      tx.update(stRef, {
        reactionCount: 2,
        clapCount: 1,
        fireCount: 1,
        heartCount: 0,
        graduationCount: 0,
        updatedAt: rTime3,
      });
    })
  );

  // Bob removes reaction CLAP
  const rTime4 = tsPast(600);
  await assertSucceeds(
    bobDb.runTransaction(async (tx) => {
      const reactRef = bobDb.collection("status_reactions").doc(`st_central_${BOB_UID}`);
      const stRef = bobDb.collection("statuses").doc("st_central");
      await tx.get(reactRef);
      await tx.get(stRef);
      tx.delete(reactRef);
      tx.update(stRef, {
        reactionCount: 1,
        clapCount: 0,
        fireCount: 1,
        heartCount: 0,
        graduationCount: 0,
        updatedAt: rTime4,
      });
    })
  );

  // 4. Owner-only viewer list & reaction analytics privacy
  const ownerViews = await assertSucceeds(facultyDb.collection("status_views").where("authorUid", "==", FACULTY_UID).get());
  if (ownerViews.size !== 2) throw new Error(`Expected 2 unique viewers, got ${ownerViews.size}`);
  const ownerReacts = await assertSucceeds(facultyDb.collection("status_reactions").where("authorUid", "==", FACULTY_UID).get());
  if (ownerReacts.size !== 1) throw new Error(`Expected 1 active reaction, got ${ownerReacts.size}`);

  // Non-owner Bob CANNOT inspect Faculty's viewer list or other users' reactions
  await assertFails(bobDb.collection("status_views").where("authorUid", "==", FACULTY_UID).get());
  await assertFails(bobDb.collection("status_views").doc(`st_central_${ALICE_UID}`).get());
  await assertFails(bobDb.collection("status_reactions").where("authorUid", "==", FACULTY_UID).get());
  await assertFails(bobDb.collection("status_reactions").doc(`st_central_${ALICE_UID}`).get());

  // Wrong-college outsider cannot view/get Faculty's central status
  await assertFails(outsiderDb.collection("statuses").doc("st_central").get());

  // 5. Branch privacy: BRANCH status only accessible to same-branch students
  await assertSucceeds(
    aliceDb.collection("statuses").doc("st_branch").set({
      authorUid: ALICE_UID,
      authorUsername: "alice_cs",
      authorAccountType: "STUDENT",
      collegeId: "mits_gwalior",
      branch: "Computer Science",
      audience: "BRANCH",
      announcementKind: "PERSONAL",
      mediaType: "TEXT",
      text: "CS lab prep at 3 PM",
      backgroundColorHex: "#7C3AED",
      viewerCount: 0,
      reactionCount: 0,
      clapCount: 0,
      fireCount: 0,
      heartCount: 0,
      graduationCount: 0,
      expiresAt: exp,
      createdAt: t,
      updatedAt: t,
    })
  );
  await assertSucceeds(bobDb.collection("statuses").doc("st_branch").get());
  await assertFails(charlieDb.collection("statuses").doc("st_branch").get());
  await assertFails(facultyDb.collection("statuses").doc("st_branch").get());

  // 6. Blocking hides status from blocked user and expired status cannot be viewed/reacted to
  await assertSucceeds(
    facultyDb.collection("users").doc(FACULTY_UID).collection("blocked_users").doc(BOB_UID).set({
      userId: FACULTY_UID,
      blockedUid: BOB_UID,
      blockedUsername: "bob_cs",
      reason: "Test block",
      createdAt: tsPast(500),
    })
  );
  await assertFails(bobDb.collection("statuses").doc("st_central").get());
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("blocked_users").doc(BOB_UID).set({
      userId: ALICE_UID,
      blockedUid: BOB_UID,
      blockedUsername: "bob_cs",
      reason: "Test block",
      createdAt: tsPast(500),
    })
  );
  await assertFails(bobDb.collection("statuses").doc("st_branch").get());

  await assertSucceeds(
    facultyDb.collection("statuses").doc("st_expired").set({
      authorUid: FACULTY_UID,
      authorUsername: "prof_sharma",
      authorAccountType: "FACULTY",
      collegeId: "mits_gwalior",
      branch: "Computer Science",
      audience: "CENTRAL",
      announcementKind: "FACULTY_PERSONAL",
      mediaType: "TEXT",
      text: "Old expired story",
      backgroundColorHex: "#0B2545",
      viewerCount: 0,
      reactionCount: 0,
      clapCount: 0,
      fireCount: 0,
      heartCount: 0,
      graduationCount: 0,
      expiresAt: tsPast(10000),
      createdAt: t,
      updatedAt: t,
    })
  );
  await assertFails(aliceDb.collection("statuses").doc("st_expired").get());
});

test("WhatsApp-style 1:1 Chat supports real-time messaging, image/document sharing, delivered/read receipts, presence, pin/archive/mute, delete, and blocking", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID, authClaimsFor("alice_cs", "STUDENT")).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID, authClaimsFor("bob_it", "STUDENT")).firestore();
  const outsiderDb = testEnv.authenticatedContext(FACULTY_UID, authClaimsFor("prof_sharma", "FACULTY")).firestore();
  const t = tsPast(5000);
  const reqId = deterministicPairId("conn", ALICE_UID, BOB_UID);
  const convId = deterministicPairId("dm", ALICE_UID, BOB_UID);

  // 1. Setup both user accounts, directory profiles (with lastSeenAt), and empty connections
  await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).set(validUserPayload(ALICE_UID, "alice_cs")));
  await assertSucceeds(bobDb.collection("users").doc(BOB_UID).set(validUserPayload(BOB_UID, "bob_it")));
  await assertSucceeds(
    aliceDb.collection("directory_profiles").doc(ALICE_UID).set(
      validDirectoryPayload(ALICE_UID, "alice_cs", "STUDENT", { lastSeenAt: t })
    )
  );
  await assertSucceeds(
    bobDb.collection("directory_profiles").doc(BOB_UID).set(
      validDirectoryPayload(BOB_UID, "bob_it", "STUDENT", { onlineVisibility: "CONNECTIONS", lastSeenAt: t })
    )
  );
  await assertSucceeds(aliceDb.collection("connections").doc(ALICE_UID).set({ userId: ALICE_UID, connectedUserIds: [], updatedAt: t }));
  await assertSucceeds(bobDb.collection("connections").doc(BOB_UID).set({ userId: BOB_UID, connectedUserIds: [], updatedAt: t }));

  // Presence & lastSeenAt update works for owner, denied for non-owner
  await assertSucceeds(
    bobDb.collection("directory_profiles").doc(BOB_UID).update({
      onlineNow: false,
      lastSeenAt: tsPast(4000),
      updatedAt: tsPast(4000),
    })
  );
  await assertFails(
    aliceDb.collection("directory_profiles").doc(BOB_UID).update({
      onlineNow: true,
      lastSeenAt: tsPast(3900),
      updatedAt: tsPast(3900),
    })
  );

  // 2. Establish accepted connection (Alice sends -> Bob accepts)
  await assertSucceeds(
    aliceDb.collection("connection_requests").doc(reqId).set({
      fromUid: ALICE_UID,
      fromUsername: "alice_cs",
      fromAccountType: "STUDENT",
      fromDepartment: "CSE",
      fromBranch: "Computer Science",
      toUid: BOB_UID,
      toUsername: "bob_it",
      toAccountType: "STUDENT",
      toDepartment: "CSE",
      toBranch: "Computer Science",
      collegeId: "mits_gwalior",
      participantUids: [ALICE_UID, BOB_UID].sort(),
      status: "PENDING",
      createdAt: t,
      updatedAt: t,
    })
  );
  await assertSucceeds(
    bobDb.runTransaction(async (tx) => {
      const reqRef = bobDb.collection("connection_requests").doc(reqId);
      const bobConnRef = bobDb.collection("connections").doc(BOB_UID);
      const aliceConnRef = bobDb.collection("connections").doc(ALICE_UID);
      await tx.get(reqRef);
      await tx.get(bobConnRef);
      await tx.get(aliceConnRef);
      tx.update(reqRef, { status: "ACCEPTED", updatedAt: tsPast(3000) });
      tx.set(bobConnRef, { userId: BOB_UID, connectedUserIds: [ALICE_UID], updatedAt: tsPast(3000) });
      tx.set(aliceConnRef, { userId: ALICE_UID, connectedUserIds: [BOB_UID], updatedAt: tsPast(3000) });
    })
  );

  // 3. Alice opens 1:1 conversation
  const cTime = tsPast(2500);
  await assertSucceeds(
    aliceDb.collection("conversations").doc(convId).set({
      participantUids: [ALICE_UID, BOB_UID].sort(),
      participantNames: { [ALICE_UID]: "alice_cs", [BOB_UID]: "bob_it" },
      participantTypes: { [ALICE_UID]: "STUDENT", [BOB_UID]: "STUDENT" },
      collegeId: "mits_gwalior",
      lastMessageText: "",
      lastMessageSenderUid: ALICE_UID,
      lastMessageType: "TEXT",
      pinnedBy: [],
      archivedBy: [],
      mutedBy: [],
      deletedBy: [],
      typingUids: [],
      unreadCounts: { [ALICE_UID]: 0, [BOB_UID]: 0 },
      createdAt: cTime,
      updatedAt: cTime,
    })
  );

  // Conversation list query is participant-scoped; outsider denied
  await assertSucceeds(aliceDb.collection("conversations").where("participantUids", "array-contains", ALICE_UID).get());
  await assertSucceeds(bobDb.collection("conversations").where("participantUids", "array-contains", BOB_UID).get());
  await assertFails(outsiderDb.collection("conversations").doc(convId).get());
  await assertFails(outsiderDb.collection("conversations").get());

  // 4. Alice sends text + image + document messages; cannot spoof Bob's senderUid
  await assertFails(
    aliceDb.collection("conversations").doc(convId).collection("messages").doc("msg_spoof").set({
      conversationId: convId,
      senderUid: BOB_UID,
      senderUsername: "bob_it",
      participantUids: [ALICE_UID, BOB_UID].sort(),
      text: "Spoofed",
      messageType: "TEXT",
      reactions: {},
      readBy: [BOB_UID],
      deliveredTo: [BOB_UID],
      editedFlag: false,
      deletedFlag: false,
      deletedForUids: [],
      createdAt: cTime,
      updatedAt: cTime,
    })
  );

  await assertSucceeds(
    aliceDb.collection("conversations").doc(convId).collection("messages").doc("msg_text_1").set({
      conversationId: convId,
      senderUid: ALICE_UID,
      senderUsername: "alice_cs",
      participantUids: [ALICE_UID, BOB_UID].sort(),
      text: "Hello Bob!",
      messageType: "TEXT",
      reactions: {},
      readBy: [ALICE_UID],
      deliveredTo: [ALICE_UID],
      editedFlag: false,
      deletedFlag: false,
      deletedForUids: [],
      createdAt: tsPast(2200),
      updatedAt: tsPast(2200),
    })
  );

  await assertSucceeds(
    aliceDb.collection("conversations").doc(convId).collection("messages").doc("msg_img_1").set({
      conversationId: convId,
      senderUid: ALICE_UID,
      senderUsername: "alice_cs",
      participantUids: [ALICE_UID, BOB_UID].sort(),
      text: "Lab diagram",
      messageType: "IMAGE",
      attachmentName: "image.jpg",
      attachmentMime: "image/jpeg",
      mediaBase64: "dGVzdF9pbWFnZV9iYXNlNjQ=",
      reactions: {},
      readBy: [ALICE_UID],
      deliveredTo: [ALICE_UID],
      editedFlag: false,
      deletedFlag: false,
      deletedForUids: [],
      createdAt: tsPast(2100),
      updatedAt: tsPast(2100),
    })
  );

  await assertSucceeds(
    aliceDb.collection("conversations").doc(convId).collection("messages").doc("msg_doc_1").set({
      conversationId: convId,
      senderUid: ALICE_UID,
      senderUsername: "alice_cs",
      participantUids: [ALICE_UID, BOB_UID].sort(),
      text: "Shared file: notes.pdf",
      messageType: "DOCUMENT",
      attachmentName: "notes.pdf",
      attachmentMime: "application/pdf",
      mediaBase64: "JVBERi0xLjQK",
      reactions: {},
      readBy: [ALICE_UID],
      deliveredTo: [ALICE_UID],
      editedFlag: false,
      deletedFlag: false,
      deletedForUids: [],
      createdAt: tsPast(2000),
      updatedAt: tsPast(2000),
    })
  );

  // Outsider cannot read or write messages in this private conversation
  await assertFails(outsiderDb.collection("conversations").doc(convId).collection("messages").get());
  await assertFails(
    outsiderDb.collection("conversations").doc(convId).collection("messages").doc("msg_hack").set({
      conversationId: convId,
      senderUid: FACULTY_UID,
      senderUsername: "prof_sharma",
      participantUids: [ALICE_UID, BOB_UID, FACULTY_UID],
      text: "Intruding",
      messageType: "TEXT",
      reactions: {},
      readBy: [FACULTY_UID],
      deliveredTo: [FACULTY_UID],
      editedFlag: false,
      deletedFlag: false,
      deletedForUids: [],
      createdAt: tsPast(1900),
      updatedAt: tsPast(1900),
    })
  );

  // 5. Bob receives delivered tick, opens thread (read tick + unread reset), replies, pins/archives/mutes
  await assertSucceeds(
    bobDb.collection("conversations").doc(convId).collection("messages").doc("msg_text_1")
      .update({ deliveredTo: [ALICE_UID, BOB_UID], updatedAt: tsPast(1800) })
  );
  await assertSucceeds(
    bobDb.collection("conversations").doc(convId).collection("messages").doc("msg_text_1")
      .update({ readBy: [ALICE_UID, BOB_UID], deliveredTo: [ALICE_UID, BOB_UID], updatedAt: tsPast(1700) })
  );
  await assertSucceeds(
    bobDb.collection("conversations").doc(convId).update({
      pinnedBy: [BOB_UID],
      mutedBy: [BOB_UID],
      archivedBy: [BOB_UID],
      [`unreadCounts.${BOB_UID}`]: 0,
      updatedAt: tsPast(1600),
    })
  );
  await assertSucceeds(
    bobDb.collection("conversations").doc(convId).collection("messages").doc("msg_reply_1").set({
      conversationId: convId,
      senderUid: BOB_UID,
      senderUsername: "bob_it",
      participantUids: [ALICE_UID, BOB_UID].sort(),
      text: "Got the PDF, thanks!",
      messageType: "TEXT",
      replyToMessageId: "msg_doc_1",
      replyToPreview: "@alice_cs: Shared file: notes.pdf",
      reactions: {},
      readBy: [BOB_UID],
      deliveredTo: [BOB_UID],
      editedFlag: false,
      deletedFlag: false,
      deletedForUids: [],
      createdAt: tsPast(1500),
      updatedAt: tsPast(1500),
    })
  );

  // 6. Alice edits her text message and deletes image for everyone (clearing mediaBase64)
  await assertSucceeds(
    aliceDb.collection("conversations").doc(convId).collection("messages").doc("msg_text_1")
      .update({ text: "Hello Bob! Ready for lab?", editedFlag: true, updatedAt: tsPast(1200) })
  );
  await assertSucceeds(
    aliceDb.collection("conversations").doc(convId).collection("messages").doc("msg_img_1").update({
      text: "This message was deleted",
      deletedFlag: true,
      mediaBase64: null,
      attachmentName: null,
      attachmentMime: null,
      updatedAt: tsPast(1100),
    })
  );

  // 7. Bob blocks Alice -> subsequent messages from Alice are denied
  await assertSucceeds(
    bobDb.collection("users").doc(BOB_UID).collection("blocked_users").doc(ALICE_UID).set({
      userId: BOB_UID,
      blockedUid: ALICE_UID,
      blockedUsername: "alice_cs",
      reason: "Blocked in chat",
      createdAt: tsPast(900),
    })
  );
  await assertFails(
    aliceDb.collection("conversations").doc(convId).collection("messages").doc("msg_blocked").set({
      conversationId: convId,
      senderUid: ALICE_UID,
      senderUsername: "alice_cs",
      participantUids: [ALICE_UID, BOB_UID].sort(),
      text: "Blocked attempt",
      messageType: "TEXT",
      reactions: {},
      readBy: [ALICE_UID],
      deliveredTo: [ALICE_UID],
      editedFlag: false,
      deletedFlag: false,
      deletedForUids: [],
      createdAt: tsPast(800),
      updatedAt: tsPast(800),
    })
  );
});

test("Status reactions work across CONNECTIONS, CONNECTIONS_AND_BRANCH, connections doc fallback, and recover drifted counts while blocking unauthorized writes", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID, authClaimsFor("alice_cs", "STUDENT")).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID, authClaimsFor("bob_it", "STUDENT")).firestore();
  const facultyDb = testEnv.authenticatedContext(FACULTY_UID, authClaimsFor("prof_sharma", "FACULTY")).firestore();
  const t = tsPast(5000);
  const exp = new Date(Date.now() + 86400000);

  await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).set(validUserPayload(ALICE_UID, "alice_cs", "STUDENT")));
  await assertSucceeds(bobDb.collection("users").doc(BOB_UID).set(validUserPayload(BOB_UID, "bob_it", "STUDENT")));
  await assertSucceeds(facultyDb.collection("users").doc(FACULTY_UID).set(validUserPayload(FACULTY_UID, "prof_sharma", "FACULTY")));
  await assertSucceeds(aliceDb.collection("directory_profiles").doc(ALICE_UID).set(validDirectoryPayload(ALICE_UID, "alice_cs", "STUDENT", { branch: "Computer Science" })));
  await assertSucceeds(bobDb.collection("directory_profiles").doc(BOB_UID).set(validDirectoryPayload(BOB_UID, "bob_it", "STUDENT", { branch: "Information Technology", department: "IT" })));
  await assertSucceeds(facultyDb.collection("directory_profiles").doc(FACULTY_UID).set(validDirectoryPayload(FACULTY_UID, "prof_sharma", "FACULTY", { branch: "Mechanical Engineering", department: "ME" })));

  // Seed connection via accepted request + connections/{uid} doc (cross-branch connection between Alice and Bob)
  const reqId = deterministicPairId("conn", ALICE_UID, BOB_UID);
  await assertSucceeds(
    aliceDb.collection("connection_requests").doc(reqId).set({
      fromUid: ALICE_UID,
      fromUsername: "alice_cs",
      fromAccountType: "STUDENT",
      fromDepartment: "CSE",
      fromBranch: "Computer Science",
      toUid: BOB_UID,
      toUsername: "bob_it",
      toAccountType: "STUDENT",
      toDepartment: "IT",
      toBranch: "Information Technology",
      collegeId: "mits_gwalior",
      participantUids: [ALICE_UID, BOB_UID].sort(),
      status: "PENDING",
      createdAt: t,
      updatedAt: t,
    })
  );
  const txTime = tsPast(3000);
  await assertSucceeds(
    bobDb.runTransaction(async (tx) => {
      const reqRef = bobDb.collection("connection_requests").doc(reqId);
      const bobConnRef = bobDb.collection("connections").doc(BOB_UID);
      const aliceConnRef = bobDb.collection("connections").doc(ALICE_UID);
      await tx.get(reqRef);
      await tx.get(bobConnRef);
      await tx.get(aliceConnRef);
      tx.update(reqRef, { status: "ACCEPTED", updatedAt: txTime });
      tx.set(bobConnRef, { userId: BOB_UID, connectedUserIds: [ALICE_UID], updatedAt: txTime });
      tx.set(aliceConnRef, { userId: ALICE_UID, connectedUserIds: [BOB_UID], updatedAt: txTime });
    })
  );

  // Also test fallback when connections/{facultyUid} has Alice connected even without a connection_requests doc
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const adminFs = ctx.firestore();
    await adminFs.collection("connections").doc(FACULTY_UID).set({
      userId: FACULTY_UID,
      connectedUserIds: [ALICE_UID],
      updatedAt: txTime,
    });
    // Legacy/drifted status doc with missing per-emoji counts and non-zero reactionCount
    await adminFs.collection("statuses").doc("st_legacy_drift").set({
      authorUid: ALICE_UID,
      authorUsername: "alice_cs",
      authorAccountType: "STUDENT",
      collegeId: "mits_gwalior",
      branch: "Computer Science",
      audience: "CONNECTIONS_AND_BRANCH",
      announcementKind: "PERSONAL",
      mediaType: "TEXT",
      text: "Drifted legacy status",
      backgroundColorHex: "#1D63ED",
      viewerCount: 0,
      reactionCount: 2,
      expiresAt: exp,
      createdAt: t,
      updatedAt: t,
    });
  });

  // Alice creates a CONNECTIONS_AND_BRANCH status (default audience in app)
  await assertSucceeds(
    aliceDb.collection("statuses").doc("st_conn_branch").set({
      authorUid: ALICE_UID,
      authorUsername: "alice_cs",
      authorAccountType: "STUDENT",
      collegeId: "mits_gwalior",
      branch: "Computer Science",
      audience: "CONNECTIONS_AND_BRANCH",
      announcementKind: "PERSONAL",
      mediaType: "TEXT",
      text: "Lab notes shared!",
      backgroundColorHex: "#1D63ED",
      viewerCount: 0,
      reactionCount: 0,
      clapCount: 0,
      fireCount: 0,
      heartCount: 0,
      graduationCount: 0,
      expiresAt: exp,
      createdAt: t,
      updatedAt: t,
    })
  );

  // Connected cross-branch user Bob reacts GRADUATION -> updates reaction -> deletes reaction
  const r1 = tsPast(1500);
  await assertSucceeds(
    bobDb.runTransaction(async (tx) => {
      const reactRef = bobDb.collection("status_reactions").doc(`st_conn_branch_${BOB_UID}`);
      const stRef = bobDb.collection("statuses").doc("st_conn_branch");
      await tx.get(reactRef);
      await tx.get(stRef);
      tx.set(reactRef, {
        statusId: "st_conn_branch",
        authorUid: ALICE_UID,
        userId: BOB_UID,
        username: "bob_it",
        reactionType: "GRADUATION",
        createdAt: r1,
        updatedAt: r1,
      });
      tx.update(stRef, {
        reactionCount: 1,
        clapCount: 0,
        fireCount: 0,
        heartCount: 0,
        graduationCount: 1,
        updatedAt: r1,
      });
    })
  );

  // Faculty connected via connections/{uid} fallback reacts HEART to CONNECTIONS_AND_BRANCH status
  const r2 = tsPast(1200);
  await assertSucceeds(
    facultyDb.runTransaction(async (tx) => {
      const reactRef = facultyDb.collection("status_reactions").doc(`st_conn_branch_${FACULTY_UID}`);
      const stRef = facultyDb.collection("statuses").doc("st_conn_branch");
      await tx.get(reactRef);
      const stSnap = await tx.get(stRef);
      tx.set(reactRef, {
        statusId: "st_conn_branch",
        authorUid: ALICE_UID,
        userId: FACULTY_UID,
        username: "prof_sharma",
        reactionType: "HEART",
        createdAt: r2,
        updatedAt: r2,
      });
      tx.update(stRef, {
        reactionCount: stSnap.data().reactionCount + 1,
        clapCount: 0,
        fireCount: 0,
        heartCount: 1,
        graduationCount: stSnap.data().graduationCount,
        updatedAt: r2,
      });
    })
  );

  // Bob reacts to drifted/legacy status doc and cleanly reconciles counts to balanced sum
  const r3 = tsPast(1000);
  await assertSucceeds(
    bobDb.runTransaction(async (tx) => {
      const reactRef = bobDb.collection("status_reactions").doc(`st_legacy_drift_${BOB_UID}`);
      const stRef = bobDb.collection("statuses").doc("st_legacy_drift");
      await tx.get(reactRef);
      await tx.get(stRef);
      tx.set(reactRef, {
        statusId: "st_legacy_drift",
        authorUid: ALICE_UID,
        userId: BOB_UID,
        username: "bob_it",
        reactionType: "FIRE",
        createdAt: r3,
        updatedAt: r3,
      });
      tx.update(stRef, {
        reactionCount: 1,
        clapCount: 0,
        fireCount: 1,
        heartCount: 0,
        graduationCount: 0,
        updatedAt: r3,
      });
    })
  );

  // Unconnected stranger CANNOT react to CONNECTIONS_AND_BRANCH status from different branch
  const strangerUid = "stranger_me_9";
  const strangerDb = testEnv.authenticatedContext(strangerUid, authClaimsFor("stranger_me", "STUDENT")).firestore();
  await assertSucceeds(
    strangerDb.collection("directory_profiles").doc(strangerUid).set(
      validDirectoryPayload(strangerUid, "stranger_me", "STUDENT", { branch: "Mechanical Engineering", department: "ME" })
    )
  );
  await assertFails(
    strangerDb.runTransaction(async (tx) => {
      const reactRef = strangerDb.collection("status_reactions").doc(`st_conn_branch_${strangerUid}`);
      const stRef = strangerDb.collection("statuses").doc("st_conn_branch");
      await tx.get(reactRef);
      await tx.get(stRef);
      tx.set(reactRef, {
        statusId: "st_conn_branch",
        authorUid: ALICE_UID,
        userId: strangerUid,
        username: "stranger_me",
        reactionType: "CLAP",
        createdAt: r3,
        updatedAt: r3,
      });
      tx.update(stRef, {
        reactionCount: 3,
        clapCount: 1,
        fireCount: 0,
        heartCount: 1,
        graduationCount: 1,
        updatedAt: r3,
      });
    })
  );

  // Owner Alice CANNOT react to her own status
  await assertFails(
    aliceDb.collection("status_reactions").doc(`st_conn_branch_${ALICE_UID}`).set({
      statusId: "st_conn_branch",
      authorUid: ALICE_UID,
      userId: ALICE_UID,
      username: "alice_cs",
      reactionType: "HEART",
      createdAt: r3,
      updatedAt: r3,
    })
  );
});

test("1:1 DM and Group file-sharing attachments validate Storage URLs, MIME types, sizes, participant access, and delete cleanup", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID, authClaimsFor("alice_cs", "STUDENT")).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID, authClaimsFor("bob_it", "STUDENT")).firestore();
  const facultyDb = testEnv.authenticatedContext(FACULTY_UID, authClaimsFor("prof_sharma", "FACULTY")).firestore();
  const t = tsPast(5000);

  await assertSucceeds(aliceDb.collection("directory_profiles").doc(ALICE_UID).set(validDirectoryPayload(ALICE_UID, "alice_cs")));
  await assertSucceeds(bobDb.collection("directory_profiles").doc(BOB_UID).set(validDirectoryPayload(BOB_UID, "bob_it")));
  await assertSucceeds(facultyDb.collection("directory_profiles").doc(FACULTY_UID).set(validDirectoryPayload(FACULTY_UID, "prof_sharma", "FACULTY")));

  // Connect Alice and Bob
  const reqId = deterministicPairId("conn", ALICE_UID, BOB_UID);
  await assertSucceeds(
    aliceDb.collection("connection_requests").doc(reqId).set({
      fromUid: ALICE_UID,
      fromUsername: "alice_cs",
      fromAccountType: "STUDENT",
      fromDepartment: "CSE",
      fromBranch: "Computer Science",
      toUid: BOB_UID,
      toUsername: "bob_it",
      toAccountType: "STUDENT",
      toDepartment: "CSE",
      toBranch: "Computer Science",
      collegeId: "mits_gwalior",
      participantUids: [ALICE_UID, BOB_UID].sort(),
      status: "PENDING",
      createdAt: t,
      updatedAt: t,
    })
  );
  const txTime = tsPast(3000);
  await assertSucceeds(
    bobDb.runTransaction(async (tx) => {
      const reqRef = bobDb.collection("connection_requests").doc(reqId);
      const aliceConnRef = bobDb.collection("connections").doc(ALICE_UID);
      const bobConnRef = bobDb.collection("connections").doc(BOB_UID);
      await tx.get(reqRef);
      await tx.get(aliceConnRef);
      await tx.get(bobConnRef);
      tx.update(reqRef, { status: "ACCEPTED", updatedAt: txTime });
      tx.set(aliceConnRef, { userId: ALICE_UID, connectedUserIds: [BOB_UID], updatedAt: txTime });
      tx.set(bobConnRef, { userId: BOB_UID, connectedUserIds: [ALICE_UID], updatedAt: txTime });
    })
  );

  // Open DM conversation
  const convId = deterministicPairId("dm", ALICE_UID, BOB_UID);
  await assertSucceeds(
    aliceDb.collection("conversations").doc(convId).set({
      participantUids: [ALICE_UID, BOB_UID].sort(),
      participantNames: { [ALICE_UID]: "alice_cs", [BOB_UID]: "bob_it" },
      participantTypes: { [ALICE_UID]: "STUDENT", [BOB_UID]: "STUDENT" },
      collegeId: "mits_gwalior",
      lastMessageText: "",
      lastMessageSenderUid: ALICE_UID,
      lastMessageType: "TEXT",
      pinnedBy: [],
      archivedBy: [],
      mutedBy: [],
      deletedBy: [],
      typingUids: [],
      unreadCounts: { [ALICE_UID]: 0, [BOB_UID]: 0 },
      createdAt: txTime,
      updatedAt: txTime,
    })
  );

  // Alice sends a PDF attachment via Firebase Storage metadata
  const mTime = tsPast(2000);
  await assertSucceeds(
    aliceDb.collection("conversations").doc(convId).collection("messages").doc("msg_pdf_1").set({
      conversationId: convId,
      senderUid: ALICE_UID,
      senderUsername: "alice_cs",
      participantUids: [ALICE_UID, BOB_UID].sort(),
      text: "OS Lecture 4",
      messageType: "DOCUMENT",
      attachmentName: "OS_Lecture_4.pdf",
      attachmentMime: "application/pdf",
      fileUrl: "https://firebasestorage.googleapis.com/v0/b/campus/o/os.pdf",
      storagePath: `chat_files/${convId}/msg_pdf_1/OS_Lecture_4.pdf`,
      fileSizeBytes: 1843200,
      reactions: {},
      readBy: [ALICE_UID],
      deliveredTo: [ALICE_UID],
      editedFlag: false,
      deletedFlag: false,
      deletedForUids: [],
      createdAt: mTime,
      updatedAt: mTime,
    })
  );

  // Bob sends a DOCX attachment (>25 MB MUST FAIL)
  await assertFails(
    bobDb.collection("conversations").doc(convId).collection("messages").doc("msg_huge_fail").set({
      conversationId: convId,
      senderUid: BOB_UID,
      senderUsername: "bob_it",
      participantUids: [ALICE_UID, BOB_UID].sort(),
      text: "",
      messageType: "DOCUMENT",
      attachmentName: "huge.docx",
      attachmentMime: "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
      fileUrl: "https://firebasestorage.googleapis.com/v0/b/campus/o/huge.docx",
      storagePath: `chat_files/${convId}/msg_huge_fail/huge.docx`,
      fileSizeBytes: 30000000,
      reactions: {},
      readBy: [BOB_UID],
      deliveredTo: [BOB_UID],
      editedFlag: false,
      deletedFlag: false,
      deletedForUids: [],
      createdAt: mTime,
      updatedAt: mTime,
    })
  );

  // Non-participant Faculty CANNOT read Alice & Bob's file message
  await assertFails(
    facultyDb.collection("conversations").doc(convId).collection("messages").doc("msg_pdf_1").get()
  );

  // Alice deletes PDF message for everyone -> clears fileUrl, storagePath, fileSizeBytes cleanly
  await assertSucceeds(
    aliceDb.collection("conversations").doc(convId).collection("messages").doc("msg_pdf_1").update({
      text: "This message was deleted",
      deletedFlag: true,
      mediaBase64: null,
      attachmentName: null,
      attachmentMime: null,
      fileUrl: null,
      storagePath: null,
      fileSizeBytes: 0,
      updatedAt: tsPast(1000),
    })
  );

  // Group chat file sharing: member sends XLSX + WEBP image, non-member cannot read/send
  await assertSucceeds(
    aliceDb.collection("groups").doc("grp_files_1").set({
      name: "MAC2025",
      description: "Notes & labs",
      category: "Academic",
      collegeId: "mits_gwalior",
      branchRestriction: "Computer Science",
      departmentRestriction: "CSE",
      semesterRestriction: "Sem 6",
      subject: "DBMS",
      privacy: "PUBLIC",
      joinPolicy: "OPEN",
      creatorUid: ALICE_UID,
      adminUids: [ALICE_UID],
      memberUids: [ALICE_UID, BOB_UID],
      pendingRequestUids: [],
      invitedUids: [],
      memberCount: 2,
      lastMessageText: "",
      createdAt: t,
      updatedAt: t,
    })
  );

  await assertSucceeds(
    bobDb.collection("groups").doc("grp_files_1").collection("messages").doc("gmsg_xlsx_1").set({
      groupId: "grp_files_1",
      senderUid: BOB_UID,
      senderUsername: "bob_it",
      memberUids: [ALICE_UID, BOB_UID],
      text: "",
      messageType: "DOCUMENT",
      attachmentName: "Lab_Attendance.xlsx",
      attachmentMime: "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
      fileUrl: "https://firebasestorage.googleapis.com/v0/b/campus/o/att.xlsx",
      storagePath: "group_files/grp_files_1/gmsg_xlsx_1/Lab_Attendance.xlsx",
      fileSizeBytes: 64200,
      reactions: {},
      readBy: [BOB_UID],
      createdAt: mTime,
      updatedAt: mTime,
    })
  );

  await assertFails(
    facultyDb.collection("groups").doc("grp_files_1").collection("messages").doc("gmsg_xlsx_1").get()
  );
});

test("Group DP and info edits enforce admin permissions and allowMembersEditInfo toggle", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const facultyDb = testEnv.authenticatedContext(FACULTY_UID).firestore();
  const t = tsPast(5000);

  // Alice creates a group with an initial DP URL and allowMembersEditInfo=false
  await assertSucceeds(
    aliceDb.collection("groups").doc("grp_dp_1").set({
      name: "MITS Coding Club",
      description: "Competitive programming & hackathons",
      category: "Club",
      collegeId: "mits_gwalior",
      branchRestriction: "Computer Science",
      departmentRestriction: "CSE",
      semesterRestriction: "",
      subject: "",
      privacy: "PUBLIC",
      joinPolicy: "OPEN",
      creatorUid: ALICE_UID,
      adminUids: [ALICE_UID],
      memberUids: [ALICE_UID, BOB_UID],
      pendingRequestUids: [],
      invitedUids: [],
      memberCount: 2,
      photoUrl: "https://firebasestorage.googleapis.com/v0/b/campus/o/dp1.jpg",
      photoStoragePath: "group_avatars/grp_dp_1/dp_1.jpg",
      photoUpdatedAt: t,
      photoUpdatedByUid: ALICE_UID,
      allowMembersEditInfo: false,
      lastMessageText: "Group created",
      createdAt: t,
      updatedAt: t,
    })
  );

  // Non-admin member Bob CANNOT change DP or name/description when allowMembersEditInfo == false
  await assertFails(
    bobDb.collection("groups").doc("grp_dp_1").update({
      photoUrl: "https://firebasestorage.googleapis.com/v0/b/campus/o/bob_hack.jpg",
      photoStoragePath: "group_avatars/grp_dp_1/dp_bob.jpg",
      photoUpdatedAt: tsPast(3000),
      photoUpdatedByUid: BOB_UID,
      updatedAt: tsPast(3000),
    })
  );
  await assertFails(
    bobDb.collection("groups").doc("grp_dp_1").update({
      name: "Bob Hijacked Club",
      updatedAt: tsPast(3000),
    })
  );

  // Regular member Bob CANNOT self-enable allowMembersEditInfo
  await assertFails(
    bobDb.collection("groups").doc("grp_dp_1").update({
      allowMembersEditInfo: true,
      updatedAt: tsPast(3000),
    })
  );

  // Admin Alice CAN update group DP, name, description, and remove DP
  await assertSucceeds(
    aliceDb.collection("groups").doc("grp_dp_1").update({
      photoUrl: "https://firebasestorage.googleapis.com/v0/b/campus/o/dp2.jpg",
      photoStoragePath: "group_avatars/grp_dp_1/dp_2.jpg",
      photoUpdatedAt: tsPast(2500),
      photoUpdatedByUid: ALICE_UID,
      updatedAt: tsPast(2500),
    })
  );
  await assertSucceeds(
    aliceDb.collection("groups").doc("grp_dp_1").update({
      name: "MITS Coding & AI Club",
      description: "Updated description by admin",
      updatedAt: tsPast(2000),
    })
  );
  await assertSucceeds(
    aliceDb.collection("groups").doc("grp_dp_1").update({
      photoUrl: null,
      photoStoragePath: null,
      photoUpdatedAt: null,
      photoUpdatedByUid: null,
      updatedAt: tsPast(1800),
    })
  );

  // Admin Alice enables allowMembersEditInfo=true
  await assertSucceeds(
    aliceDb.collection("groups").doc("grp_dp_1").update({
      allowMembersEditInfo: true,
      updatedAt: tsPast(1500),
    })
  );

  // Regular member Bob CAN now update DP and description, but STILL cannot toggle allowMembersEditInfo
  await assertSucceeds(
    bobDb.collection("groups").doc("grp_dp_1").update({
      photoUrl: "https://firebasestorage.googleapis.com/v0/b/campus/o/dp_bob_ok.jpg",
      photoStoragePath: "group_avatars/grp_dp_1/dp_bob_ok.jpg",
      photoUpdatedAt: tsPast(1200),
      photoUpdatedByUid: BOB_UID,
      updatedAt: tsPast(1200),
    })
  );
  await assertFails(
    bobDb.collection("groups").doc("grp_dp_1").update({
      allowMembersEditInfo: false,
      updatedAt: tsPast(1100),
    })
  );

  // Non-member Faculty CANNOT edit DP or group info even when allowMembersEditInfo == true
  await assertFails(
    facultyDb.collection("groups").doc("grp_dp_1").update({
      photoUrl: "https://firebasestorage.googleapis.com/v0/b/campus/o/outsider.jpg",
      photoStoragePath: "group_avatars/grp_dp_1/outsider.jpg",
      photoUpdatedAt: tsPast(1000),
      photoUpdatedByUid: FACULTY_UID,
      updatedAt: tsPast(1000),
    })
  );

  // Admin Alice CAN set and clear photoBase64 fallback DP when Storage is unprovisioned
  await assertSucceeds(
    aliceDb.collection("groups").doc("grp_dp_1").update({
      photoUrl: null,
      photoStoragePath: null,
      photoBase64: "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mNk",
      photoUpdatedAt: tsPast(900),
      photoUpdatedByUid: ALICE_UID,
      updatedAt: tsPast(900),
    })
  );

  // Oversized photoBase64 (> 250000 chars) MUST FAIL
  await assertFails(
    aliceDb.collection("groups").doc("grp_dp_1").update({
      photoBase64: "A".repeat(250001),
      photoUpdatedAt: tsPast(850),
      photoUpdatedByUid: ALICE_UID,
      updatedAt: tsPast(850),
    })
  );

  // Member Bob CAN update photoBase64 when allowMembersEditInfo == true, and Alice can clear it
  await assertSucceeds(
    bobDb.collection("groups").doc("grp_dp_1").update({
      photoUrl: null,
      photoStoragePath: null,
      photoBase64: "R0lGODlhAQABAIAAAAUEBAAAACwAAAAAAQABAAACAkQBADs=",
      photoUpdatedAt: tsPast(800),
      photoUpdatedByUid: BOB_UID,
      updatedAt: tsPast(800),
    })
  );
  await assertSucceeds(
    aliceDb.collection("groups").doc("grp_dp_1").update({
      photoUrl: null,
      photoStoragePath: null,
      photoBase64: null,
      photoUpdatedAt: null,
      photoUpdatedByUid: null,
      updatedAt: tsPast(700),
    })
  );
});

test("Central Status publishing is strictly restricted to verified Faculty accounts and blocked for Students and unverified Faculty", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID, authClaimsFor("alice_cs", "STUDENT")).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID, authClaimsFor("bob_it", "STUDENT")).firestore();
  const facultyDb = testEnv.authenticatedContext(FACULTY_UID, authClaimsFor("prof_sharma", "FACULTY")).firestore();
  const pendingFacUid = "pending_faculty_6";
  const pendingFacDb = testEnv.authenticatedContext(pendingFacUid, authClaimsFor("pending_prof", "FACULTY")).firestore();
  const charlieItUid = "charlie_it_6";
  const charlieDb = testEnv.authenticatedContext(charlieItUid, authClaimsFor("charlie_it", "STUDENT")).firestore();
  const t = tsPast(5000);
  const exp = new Date(Date.now() + 86400000);

  await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).set(validUserPayload(ALICE_UID, "alice_cs", "STUDENT")));
  await assertSucceeds(bobDb.collection("users").doc(BOB_UID).set(validUserPayload(BOB_UID, "bob_it", "STUDENT")));
  await assertSucceeds(facultyDb.collection("users").doc(FACULTY_UID).set(validUserPayload(FACULTY_UID, "prof_sharma", "FACULTY")));

  await assertSucceeds(aliceDb.collection("directory_profiles").doc(ALICE_UID).set(validDirectoryPayload(ALICE_UID, "alice_cs", "STUDENT")));
  await assertSucceeds(bobDb.collection("directory_profiles").doc(BOB_UID).set(validDirectoryPayload(BOB_UID, "bob_it", "STUDENT", { branch: "Information Technology", department: "IT" })));
  await assertSucceeds(facultyDb.collection("directory_profiles").doc(FACULTY_UID).set(validDirectoryPayload(FACULTY_UID, "prof_sharma", "FACULTY")));
  await assertSucceeds(charlieDb.collection("directory_profiles").doc(charlieItUid).set(validDirectoryPayload(charlieItUid, "charlie_it", "STUDENT", { branch: "Information Technology", department: "IT" })));

  // Connect Alice & Bob so we can test CONNECTIONS privacy
  await assertSucceeds(aliceDb.collection("connections").doc(ALICE_UID).set({ userId: ALICE_UID, connectedUserIds: [], updatedAt: t }));
  await assertSucceeds(bobDb.collection("connections").doc(BOB_UID).set({ userId: BOB_UID, connectedUserIds: [], updatedAt: t }));
  const reqId = deterministicPairId("conn", ALICE_UID, BOB_UID);
  await assertSucceeds(
    aliceDb.collection("connection_requests").doc(reqId).set({
      fromUid: ALICE_UID,
      fromUsername: "alice_cs",
      fromAccountType: "STUDENT",
      fromDepartment: "CSE",
      fromBranch: "Computer Science",
      toUid: BOB_UID,
      toUsername: "bob_it",
      toAccountType: "STUDENT",
      toDepartment: "IT",
      toBranch: "Information Technology",
      collegeId: "mits_gwalior",
      participantUids: [ALICE_UID, BOB_UID].sort(),
      status: "PENDING",
      createdAt: t,
      updatedAt: t,
    })
  );
  const txTime = tsPast(3000);
  await assertSucceeds(
    bobDb.runTransaction(async (tx) => {
      const reqRef = bobDb.collection("connection_requests").doc(reqId);
      const aRef = bobDb.collection("connections").doc(ALICE_UID);
      const bRef = bobDb.collection("connections").doc(BOB_UID);
      await tx.get(reqRef);
      await tx.get(aRef);
      await tx.get(bRef);
      tx.update(reqRef, { status: "ACCEPTED", updatedAt: txTime });
      tx.set(aRef, { userId: ALICE_UID, connectedUserIds: [BOB_UID], updatedAt: txTime });
      tx.set(bRef, { userId: BOB_UID, connectedUserIds: [ALICE_UID], updatedAt: txTime });
    })
  );

  // 1. Student CANNOT publish a CENTRAL status (even with announcementKind = PERSONAL)
  await assertFails(
    aliceDb.collection("statuses").doc("st_student_central").set({
      authorUid: ALICE_UID,
      authorUsername: "alice_cs",
      authorAccountType: "STUDENT",
      collegeId: "mits_gwalior",
      branch: "Computer Science",
      audience: "CENTRAL",
      announcementKind: "PERSONAL",
      mediaType: "TEXT",
      text: "Student trying Central Status",
      backgroundColorHex: "#1D63ED",
      viewerCount: 0,
      reactionCount: 0,
      clapCount: 0,
      fireCount: 0,
      heartCount: 0,
      graduationCount: 0,
      expiresAt: exp,
      createdAt: t,
      updatedAt: t,
    })
  );

  // 2. Student CANNOT spoof authorAccountType=FACULTY on CENTRAL or CONNECTIONS statuses
  await assertFails(
    aliceDb.collection("statuses").doc("st_student_spoof_central").set({
      authorUid: ALICE_UID,
      authorUsername: "alice_cs",
      authorAccountType: "FACULTY",
      collegeId: "mits_gwalior",
      branch: "Computer Science",
      audience: "CENTRAL",
      announcementKind: "FACULTY_PERSONAL",
      mediaType: "TEXT",
      text: "Spoofing faculty role",
      backgroundColorHex: "#1D63ED",
      viewerCount: 0,
      reactionCount: 0,
      clapCount: 0,
      fireCount: 0,
      heartCount: 0,
      graduationCount: 0,
      expiresAt: exp,
      createdAt: t,
      updatedAt: t,
    })
  );
  await assertFails(
    aliceDb.collection("statuses").doc("st_student_spoof_conn").set({
      authorUid: ALICE_UID,
      authorUsername: "alice_cs",
      authorAccountType: "FACULTY",
      collegeId: "mits_gwalior",
      branch: "Computer Science",
      audience: "CONNECTIONS",
      announcementKind: "PERSONAL",
      mediaType: "TEXT",
      text: "Spoofed connections update",
      backgroundColorHex: "#1D63ED",
      viewerCount: 0,
      reactionCount: 0,
      clapCount: 0,
      fireCount: 0,
      heartCount: 0,
      graduationCount: 0,
      expiresAt: exp,
      createdAt: t,
      updatedAt: t,
    })
  );

  // 3. Student CANNOT escalate accountType in /users or /directory_profiles
  await assertFails(aliceDb.collection("users").doc(ALICE_UID).update({ accountType: "FACULTY", updatedAt: tsPast(1000) }));
  await assertFails(aliceDb.collection("directory_profiles").doc(ALICE_UID).update({ accountType: "FACULTY", updatedAt: tsPast(1000) }));

  // 4. Student CAN publish CONNECTIONS & CONNECTIONS_AND_BRANCH, and CANNOT later update audience to CENTRAL
  await assertSucceeds(
    aliceDb.collection("statuses").doc("st_student_conn").set({
      authorUid: ALICE_UID,
      authorUsername: "alice_cs",
      authorAccountType: "STUDENT",
      collegeId: "mits_gwalior",
      branch: "Computer Science",
      audience: "CONNECTIONS",
      announcementKind: "PERSONAL",
      mediaType: "TEXT",
      text: "Connections only note",
      backgroundColorHex: "#7C3AED",
      viewerCount: 0,
      reactionCount: 0,
      clapCount: 0,
      fireCount: 0,
      heartCount: 0,
      graduationCount: 0,
      expiresAt: exp,
      createdAt: t,
      updatedAt: t,
    })
  );
  await assertSucceeds(
    aliceDb.collection("statuses").doc("st_student_conn_branch").set({
      authorUid: ALICE_UID,
      authorUsername: "alice_cs",
      authorAccountType: "STUDENT",
      collegeId: "mits_gwalior",
      branch: "Computer Science",
      audience: "CONNECTIONS_AND_BRANCH",
      announcementKind: "PERSONAL",
      mediaType: "TEXT",
      text: "CSE & friends note",
      backgroundColorHex: "#06B6D4",
      viewerCount: 0,
      reactionCount: 0,
      clapCount: 0,
      fireCount: 0,
      heartCount: 0,
      graduationCount: 0,
      expiresAt: exp,
      createdAt: t,
      updatedAt: t,
    })
  );
  await assertFails(
    aliceDb.collection("statuses").doc("st_student_conn").update({
      audience: "CENTRAL",
      updatedAt: tsPast(800),
    })
  );

  // Accepted connection Bob can read Student's CONNECTIONS status; unconnected Charlie cannot
  await assertSucceeds(bobDb.collection("statuses").doc("st_student_conn").get());
  await assertFails(charlieDb.collection("statuses").doc("st_student_conn").get());

  // 5. Unverified (PENDING) Faculty cannot self-verify without verified token and cannot publish CENTRAL
  const forgedVerifiedFaculty = {
    ...validUserPayload(pendingFacUid, "unverified_prof", "FACULTY"),
    collegeEmailVerified: false,
    verificationStatus: "VERIFIED",
  };
  await assertFails(pendingFacDb.collection("users").doc(pendingFacUid).set(forgedVerifiedFaculty));

  // Unverified @gmail.com user cannot register in /users
  await assertFails(
    pendingFacDb.collection("users").doc(pendingFacUid).set({
      ...validUserPayload(pendingFacUid, "pending_prof", "FACULTY"),
      email: "pending_prof@gmail.com",
      collegeEmail: "pending_prof@gmail.com",
      collegeEmailVerified: false,
      verificationStatus: "PENDING",
    })
  );

  // Even if a PENDING faculty doc exists from legacy migration, they cannot publish CENTRAL status
  const validPendingFaculty = {
    ...validUserPayload(pendingFacUid, "pending_prof", "FACULTY"),
    verificationStatus: "PENDING",
  };
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx.firestore().collection("users").doc(pendingFacUid).set(validPendingFaculty);
  });
  await assertFails(
    pendingFacDb.collection("statuses").doc("st_pending_fac_central").set({
      authorUid: pendingFacUid,
      authorUsername: "pending_prof",
      authorAccountType: "FACULTY",
      collegeId: "mits_gwalior",
      branch: "Computer Science",
      audience: "CENTRAL",
      announcementKind: "OFFICIAL_ANNOUNCEMENT",
      mediaType: "TEXT",
      text: "Unverified faculty central attempt",
      backgroundColorHex: "#0B2545",
      viewerCount: 0,
      reactionCount: 0,
      clapCount: 0,
      fireCount: 0,
      heartCount: 0,
      graduationCount: 0,
      expiresAt: exp,
      createdAt: t,
      updatedAt: t,
    })
  );

  // 6. Verified Faculty CAN publish CENTRAL status + OFFICIAL_ANNOUNCEMENT, visible to all eligible campus users
  await assertSucceeds(
    facultyDb.collection("statuses").doc("st_faculty_central_official").set({
      authorUid: FACULTY_UID,
      authorUsername: "prof_sharma",
      authorAccountType: "FACULTY",
      collegeId: "mits_gwalior",
      branch: "Computer Science",
      audience: "CENTRAL",
      announcementKind: "OFFICIAL_ANNOUNCEMENT",
      mediaType: "TEXT",
      text: "Campus-wide exam timetable released.",
      backgroundColorHex: "#0B2545",
      viewerCount: 0,
      reactionCount: 0,
      clapCount: 0,
      fireCount: 0,
      heartCount: 0,
      graduationCount: 0,
      expiresAt: exp,
      createdAt: t,
      updatedAt: t,
    })
  );
  await assertSucceeds(aliceDb.collection("statuses").doc("st_faculty_central_official").get());
  await assertSucceeds(charlieDb.collection("statuses").doc("st_faculty_central_official").get());
});

test("Email OTP security locks OTP collections from clients and enforces domain-matched roles", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  const studentDb = testEnv.authenticatedContext(ALICE_UID, authClaimsFor("alice_cs", "STUDENT")).firestore();
  const facultyDb = testEnv.authenticatedContext(FACULTY_UID, authClaimsFor("prof_sharma", "FACULTY")).firestore();
  const gmailDb = testEnv.authenticatedContext("gmail_user_1", {
    email: "random@gmail.com",
    email_verified: true,
    collegeEmail: "random@gmail.com",
    collegeEmailVerified: true,
  }).firestore();
  const unverifiedStudentDb = testEnv.authenticatedContext("unverified_stu_1", {
    email: "alice_cs@mitsgwl.ac.in",
    email_verified: false,
  }).firestore();
  const t = tsPast(2000);

  // 1. Clients (unauthenticated or authenticated) CANNOT read or write OTP or rate limit docs
  await assertFails(unauthDb.collection("email_otps").doc("email_123").get());
  await assertFails(studentDb.collection("email_otps").doc("email_123").get());
  await assertFails(studentDb.collection("email_otps").doc("email_123").set({ otp: "123456", createdAt: t }));
  await assertFails(studentDb.collection("otp_rate_limits").doc("rl_123").set({ count: 0 }));

  // 2. Personal gmail account is blocked even with verified token
  await assertFails(
    gmailDb.collection("users").doc("gmail_user_1").set({
      ...validUserPayload("gmail_user_1", "random_user", "STUDENT"),
      email: "random@gmail.com",
      collegeEmail: "random@gmail.com",
    })
  );

  // 3. Student email without verified OTP token cannot register
  await assertFails(
    unverifiedStudentDb.collection("users").doc("unverified_stu_1").set(
      validUserPayload("unverified_stu_1", "alice_cs", "STUDENT")
    )
  );

  // 4. Student (@mitsgwl.ac.in) CANNOT spoof FACULTY role or accountType
  await assertFails(
    studentDb.collection("users").doc(ALICE_UID).set({
      ...validUserPayload(ALICE_UID, "alice_cs", "FACULTY"),
      email: "alice_cs@mitsgwl.ac.in",
      collegeEmail: "alice_cs@mitsgwl.ac.in",
    })
  );

  // 5. Faculty (@mitsgwalior.in) CANNOT register with STUDENT role/token mismatch
  await assertFails(
    facultyDb.collection("users").doc(FACULTY_UID).set({
      ...validUserPayload(FACULTY_UID, "prof_sharma", "STUDENT"),
      email: "prof_sharma@mitsgwalior.in",
      collegeEmail: "prof_sharma@mitsgwalior.in",
    })
  );

  // 6. Valid Student & Faculty registrations succeed and lock email/role against later updates
  await assertSucceeds(studentDb.collection("users").doc(ALICE_UID).set(validUserPayload(ALICE_UID, "alice_cs", "STUDENT")));
  await assertSucceeds(facultyDb.collection("users").doc(FACULTY_UID).set(validUserPayload(FACULTY_UID, "prof_sharma", "FACULTY")));

  await assertFails(studentDb.collection("users").doc(ALICE_UID).update({ role: "FACULTY", updatedAt: tsPast(500) }));
  await assertFails(studentDb.collection("users").doc(ALICE_UID).update({ collegeEmail: "prof_sharma@mitsgwalior.in", updatedAt: tsPast(500) }));
  await assertSucceeds(studentDb.collection("users").doc(ALICE_UID).update({ semester: "Sem 7", updatedAt: tsPast(500) }));
});





