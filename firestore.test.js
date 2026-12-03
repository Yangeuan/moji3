const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_scholar_01";
const BOB_UID = "bob_scholar_02";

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

function pastDate(msAgo = 2000) {
  return new Date(Date.now() - msAgo);
}

function makeStudySession(uid = ALICE_UID, ts = pastDate()) {
  return {
    userId: uid,
    title: "理解 Transformer 自注意力机制",
    source: "DEEPSEEK",
    topic: "深度学习",
    summary: "通过 QKV 矩阵点积计算词元间相关性，解决长距离依赖问题。",
    tags: ["Transformer", "Attention"],
    noteSections: [
      {
        heading: "核心原理",
        content: "每个词元生成 Query、Key、Value 向量并按缩放点积聚合。",
        keyTakeaway: "缩放因子 sqrt(d_k) 防止 softmax 梯度消失。",
        codeOrFormula: "Attention(Q,K,V) = softmax(QK^T / sqrt(d_k))V",
      },
    ],
    mindNodes: [
      {
        nodeId: "n1",
        parentId: "",
        title: "Self-Attention",
        detail: "并行捕捉序列全局依赖",
        level: 0,
      },
    ],
    followUpTrail: "先问为何 RNN 慢，再追问为何要除以 sqrt(d_k)。",
    rawExcerpt: "User: 为什么 Transformer 要缩放点积？",
    cardCount: 3,
    quizCount: 2,
    misconceptionCount: 1,
    createdAt: ts,
    updatedAt: ts,
  };
}

function makeFlashcard(uid = ALICE_UID, sessionId = "sess_1", ts = pastDate()) {
  return {
    userId: uid,
    sessionId,
    sessionTitle: "理解 Transformer 自注意力机制",
    topic: "深度学习",
    front: "为什么自注意力点积要除以 sqrt(d_k)？",
    back: "维度 d_k 较大时点积方差增大，会使 softmax 进入饱和区导致梯度过小。",
    hint: "想象方差与 softmax 饱和",
    easeFactor: 2.5,
    intervalDays: 0,
    repetitions: 0,
    nextReviewAtMillis: Date.now(),
    createdAt: ts,
    updatedAt: ts,
  };
}

function makeQuizQuestion(uid = ALICE_UID, sessionId = "sess_1", ts = pastDate()) {
  return {
    userId: uid,
    sessionId,
    sessionTitle: "理解 Transformer 自注意力机制",
    conceptTag: "缩放点积",
    question: "如果不对 QK^T 做 sqrt(d_k) 缩放，最可能出现什么问题？",
    options: [
      "softmax 梯度趋近于零",
      "模型参数量翻倍",
      "推理速度变快十倍",
      "完全无法计算矩阵乘法",
    ],
    correctIndex: 0,
    explanation: "大方差输入会把 softmax 推入极端饱和区，反向传播梯度消失。",
    status: "UNANSWERED",
    lastSelectedIndex: -1,
    attemptCount: 0,
    createdAt: ts,
    updatedAt: ts,
  };
}

function makeMisconception(uid = ALICE_UID, sessionId = "sess_1", ts = pastDate()) {
  return {
    userId: uid,
    sessionId,
    sessionTitle: "理解 Transformer 自注意力机制",
    userQuestion: "多头注意力是不是只是把参数复制了几份？",
    trapSummary: "误以为多头注意力会成倍增加总隐藏维度与计算量。",
    correction: "每个头将总维度 d_model 拆分到 d_model/h，总计算量与单头相当。",
    nextInquiry: "多头之间如何避免学到完全相同的特征？",
    resolved: false,
    createdAt: ts,
    updatedAt: ts,
  };
}

function makeFeynmanAttempt(uid = ALICE_UID, sessionId = "sess_1", ts = pastDate()) {
  return {
    userId: uid,
    sessionId,
    conceptTitle: "自注意力缩放因子",
    userExplanation: "就像给全班同学打分，如果分数动辄上千分，第一名就会拿走几乎全部权重，除以根号维度能把分数拉回合理区间。",
    score: 88,
    strengths: ["类比直观易懂", "准确抓住了权重过度集中问题"],
    gaps: ["可以进一步点明这会导致反向传播梯度消失"],
    refinedModelAnswer: "除以 sqrt(d_k) 让点积方差稳定在 1 附近，避免 softmax 输出过于极端从而保持梯度畅通。",
    createdAt: ts,
    updatedAt: ts,
  };
}

test("Unauthenticated users cannot read or write any collection", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauthDb.collection(`users/${ALICE_UID}/studySessions`).get());
  await assertFails(
    unauthDb.doc(`users/${ALICE_UID}/studySessions/sess_1`).set(makeStudySession())
  );
  await assertFails(
    unauthDb.doc(`users/${ALICE_UID}/flashcards/card_1`).set(makeFlashcard())
  );
  await assertFails(
    unauthDb.doc(`users/${ALICE_UID}/quizQuestions/q_1`).set(makeQuizQuestion())
  );
  await assertFails(
    unauthDb.doc(`users/${ALICE_UID}/misconceptions/m_1`).set(makeMisconception())
  );
  await assertFails(
    unauthDb.doc(`users/${ALICE_UID}/feynmanAttempts/f_1`).set(makeFeynmanAttempt())
  );
});

test("Owner can create, list, update, and delete StudySessions; shadow fields and createdAt mutation fail", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const ref = aliceDb.doc(`users/${ALICE_UID}/studySessions/sess_1`);

  await assertSucceeds(ref.set(makeStudySession()));
  await assertSucceeds(aliceDb.collection(`users/${ALICE_UID}/studySessions`).get());

  // Valid partial update
  await assertSucceeds(
    ref.update({
      title: "深入理解 Transformer 注意力",
      cardCount: 4,
      updatedAt: pastDate(500),
    })
  );

  // Reject immutable createdAt mutation
  await assertFails(
    ref.update({
      createdAt: pastDate(100),
      updatedAt: pastDate(100),
    })
  );

  // Reject ghost field ("id" or "isVerified")
  await assertFails(
    aliceDb.doc(`users/${ALICE_UID}/studySessions/sess_ghost`).set({
      ...makeStudySession(),
      id: "sess_ghost",
    })
  );

  // Reject future timestamp
  await assertFails(
    aliceDb.doc(`users/${ALICE_UID}/studySessions/sess_future`).set(
      makeStudySession(ALICE_UID, new Date(Date.now() + 60000))
    )
  );

  await assertSucceeds(ref.delete());
});

test("Owner can create, SM-2 review, edit, and delete Flashcards", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const ref = aliceDb.doc(`users/${ALICE_UID}/flashcards/card_1`);

  await assertSucceeds(ref.set(makeFlashcard()));
  await assertSucceeds(aliceDb.collection(`users/${ALICE_UID}/flashcards`).get());

  // SM-2 review partial update
  await assertSucceeds(
    ref.update({
      easeFactor: 2.6,
      intervalDays: 1,
      repetitions: 1,
      nextReviewAtMillis: Date.now() + 86400000,
      lastReviewedAt: pastDate(500),
      updatedAt: pastDate(500),
    })
  );

  // Edit front/back/hint partial update
  await assertSucceeds(
    ref.update({
      front: "更新后的卡片问题",
      back: "更新后的卡片答案",
      hint: "新提示",
      updatedAt: pastDate(300),
    })
  );

  // Value poisoning: invalid easeFactor
  await assertFails(
    ref.update({
      easeFactor: 99.0,
      updatedAt: pastDate(200),
    })
  );

  await assertSucceeds(ref.delete());
});

test("Owner can create and answer QuizQuestions; out-of-bounds index fails", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const ref = aliceDb.doc(`users/${ALICE_UID}/quizQuestions/q_1`);

  await assertSucceeds(ref.set(makeQuizQuestion()));
  await assertSucceeds(
    ref.update({
      status: "CORRECT",
      lastSelectedIndex: 0,
      attemptCount: 1,
      updatedAt: pastDate(400),
    })
  );

  // Reject invalid status enum
  await assertFails(
    ref.update({
      status: "SKIPPED",
      updatedAt: pastDate(200),
    })
  );

  await assertSucceeds(ref.delete());
});

test("Owner can create and toggle resolved on Misconceptions", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const ref = aliceDb.doc(`users/${ALICE_UID}/misconceptions/m_1`);

  await assertSucceeds(ref.set(makeMisconception()));
  await assertSucceeds(
    ref.update({
      resolved: true,
      updatedAt: pastDate(400),
    })
  );
  await assertSucceeds(ref.delete());
});

test("Owner can create and delete FeynmanAttempts; updates are denied (immutable logs)", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const ref = aliceDb.doc(`users/${ALICE_UID}/feynmanAttempts/f_1`);

  await assertSucceeds(ref.set(makeFeynmanAttempt()));
  await assertFails(
    ref.update({
      score: 100,
      updatedAt: pastDate(200),
    })
  );
  await assertSucceeds(ref.delete());
});

test("Cross-user isolation: Bob cannot read, list, write, or delete Alice's learning data", async () => {
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const adminDb = ctx.firestore();
    await adminDb.doc(`users/${ALICE_UID}/studySessions/sess_1`).set(makeStudySession());
    await adminDb.doc(`users/${ALICE_UID}/flashcards/card_1`).set(makeFlashcard());
    await adminDb.doc(`users/${ALICE_UID}/quizQuestions/q_1`).set(makeQuizQuestion());
    await adminDb.doc(`users/${ALICE_UID}/misconceptions/m_1`).set(makeMisconception());
    await adminDb.doc(`users/${ALICE_UID}/feynmanAttempts/f_1`).set(makeFeynmanAttempt());
  });

  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  await assertFails(bobDb.collection(`users/${ALICE_UID}/studySessions`).get());
  await assertFails(bobDb.doc(`users/${ALICE_UID}/studySessions/sess_1`).get());
  await assertFails(bobDb.doc(`users/${ALICE_UID}/flashcards/card_1`).delete());
  await assertFails(
    bobDb.doc(`users/${ALICE_UID}/misconceptions/m_1`).update({
      resolved: true,
      updatedAt: pastDate(200),
    })
  );
  await assertFails(
    bobDb.doc(`users/${ALICE_UID}/feynmanAttempts/f_bob`).set(makeFeynmanAttempt(BOB_UID))
  );
  await assertFails(bobDb.collection(`users/${ALICE_UID}/dailyLogs`).get());
});

test("Owner can create and increment DailyStudyLogs; malformed dateKey and cross-user fail", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const ts = pastDate(5000);
  const logRef = aliceDb.doc(`users/${ALICE_UID}/dailyLogs/2026-11-20`);

  await assertSucceeds(
    logRef.set({
      userId: ALICE_UID,
      dateKey: "2026-11-20",
      activityCount: 1,
      reviewCount: 1,
      quizCount: 0,
      feynmanCount: 0,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  await assertSucceeds(
    logRef.update({
      activityCount: 3,
      reviewCount: 2,
      quizCount: 1,
      updatedAt: pastDate(500),
    })
  );

  await assertSucceeds(aliceDb.collection(`users/${ALICE_UID}/dailyLogs`).get());

  // Reject malformed dateKey
  await assertFails(
    aliceDb.doc(`users/${ALICE_UID}/dailyLogs/not-a-date`).set({
      userId: ALICE_UID,
      dateKey: "not-a-date",
      activityCount: 1,
      reviewCount: 1,
      quizCount: 0,
      feynmanCount: 0,
      createdAt: ts,
      updatedAt: ts,
    })
  );
});

test("Owner can save personal noteAnnotations and edit misconception text", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const sessRef = aliceDb.doc(`users/${ALICE_UID}/studySessions/sess_annot`);
  const miscRef = aliceDb.doc(`users/${ALICE_UID}/misconceptions/m_edit`);

  await assertSucceeds(sessRef.set(makeStudySession()));
  await assertSucceeds(
    sessRef.update({
      noteSections: [
        {
          heading: "核心原理",
          content: "更新后的结构讲解",
          keyTakeaway: "缩放因子防止梯度消失",
          codeOrFormula: "Attention(Q,K,V)",
          userAnnotation: "我的个人批注：类似于先做标准化再进 softmax",
        },
      ],
      updatedAt: pastDate(400),
    })
  );

  await assertSucceeds(miscRef.set(makeMisconception(ALICE_UID, "sess_annot")));
  await assertSucceeds(
    miscRef.update({
      trapSummary: "修正后的误区总结",
      correction: "更精准的心智模型",
      nextInquiry: "继续追问多头正交性",
      updatedAt: pastDate(300),
    })
  );
});

test("Owner can store extracted keyConcepts and feynmanRubrics; malformed list types fail", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const ref = aliceDb.doc(`users/${ALICE_UID}/studySessions/sess_engine`);

  await assertSucceeds(
    ref.set({
      ...makeStudySession(),
      keyConcepts: [
        {
          name: "缩放点积注意力",
          definition: "通过除以 sqrt(d_k) 抑制大维度点积方差，保持 softmax 梯度稳定。",
          importance: "核心",
          analogy: "像把全班百分制分数归一化后再评定权重。",
        },
      ],
      feynmanRubrics: [
        {
          conceptName: "缩放点积注意力",
          mustCoverPoints: ["说明点积随维度增大方差变大", "解释 softmax 进入饱和区会导致梯度消失"],
          jargonAvoidanceHint: "不要只背诵公式，需用通俗语言说明为什么必须缩放",
          passingChecklist: "能让初学者听懂不缩放时的极端权重现象与梯度后果",
        },
      ],
    })
  );

  await assertFails(
    aliceDb.doc(`users/${ALICE_UID}/studySessions/sess_bad_rubric`).set({
      ...makeStudySession(),
      feynmanRubrics: ["invalid_string_instead_of_map"],
    })
  );
});


