export type User = {
  username: string;
  displayName: string;
  role: "TEACHER" | "STUDENT";
};
export type Result = {
  lessonId: number;
  version?: number;
  attemptId: number;
  correct: number;
  total: number;
  passed: boolean;
};
export type Student = {
  id: number;
  username: string;
  displayName: string;
  passed: number;
  progress: number;
  results: Result[];
};
export type Lesson = {
  id: number;
  title: string;
  position: number;
  questionCount: number;
  bankSize: number;
};
export type Block = { number: number; title: string; archived: boolean };
export type Catalog = {
  id: number;
  title: string;
  position: number;
  version: number;
  hasDraft: boolean;
  archived: boolean;
};
export type Minutes = {
  video: number;
  guided: number;
  intensive: number;
  integration: number;
  exam: number;
};
export type Group = {
  blocks?: Block[];
  activeBlock?: number;
  enforceExit?: boolean;

  id: number;
  name: string;
  students: Student[];
  lessons: Lesson[];
  reviews: {
    id: number;
    displayName: string;
    topic: string;
    lessonId: number;
  }[];
};
export type Question = {
  skill?: string;
  objective?: string;
  errorType?: string;
  reinforcementSection?: string;
  type?: string;
  options?: string[];
  section?: string;
  caseSensitive?: boolean;
  punctuationSensitive?: boolean;
  spaceSensitive?: boolean;
  commonErrors?: { answer: string; explanation: string }[];

  prompt: string;
  topic: string;
  explanation: string;
  answers: string[];
  difficulty: number;
};
export type SectionQuota = { name: string; count: number };
export type Draft = {
  practiceSections?: SectionQuota[];
  instructions?: string;
  minutes?: Minutes;
  examQuestions?: Question[];
  examQuestionsPerAttempt?: number;

  title: string;
  questionsPerAttempt: number;
  questions: Question[];
};
export type Mode = "PRACTICE" | "EXAM" | "REINFORCEMENT";
type SectionProgress = {
  sectionIndex?: number;
  sectionName?: string;
  sectionCount?: number;
};
export type StudentLesson = Lesson &
  SectionProgress & {
    groupName: string;
    results: Result[];
    status: Mode | "PASSED" | "REVIEW_PENDING";
    groupId: number;
    blockNo: number;
    instructions: string;
    minutes: Minutes;
    enforceExit: boolean;
    version: number;
  };
export type Attempt = SectionProgress & {
  attemptId: number;
  mode: Mode;
  questions: Prompt[];
  enforceExit: boolean;
};
export type Prompt = {
  id: number;
  prompt: string;
  options?: string[];
  type?: string;
  section?: string;
};
export type Feedback = {
  pending?: boolean;
  correct: boolean;
  expected: string;
  explanation: string;
};
export type Correction = Feedback & { finished: boolean };
export type Grade = Result & {
  pending?: boolean;
  feedback: (Feedback & { questionId: number })[];
};
export const percent = (r: Result) =>
  new Intl.NumberFormat("es-HN", { maximumFractionDigits: 1 }).format(
    (100 * r.correct) / r.total,
  ) + " %";
