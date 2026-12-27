export type User = {
  username: string;
  displayName: string;
  role: "TEACHER" | "STUDENT";
};
export type Result = {
  lessonId: number;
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
export type Group = {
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
  prompt: string;
  topic: string;
  explanation: string;
  answers: string[];
  difficulty: number;
};
export type Draft = {
  title: string;
  questionsPerAttempt: number;
  questions: Question[];
};
export type Mode = "PRACTICE" | "EXAM" | "REINFORCEMENT";
export type StudentLesson = Lesson & {
  groupName: string;
  results: Result[];
  status: Mode | "PASSED";
};
export type Attempt = {
  attemptId: number;
  mode: Mode;
  questions: { id: number; prompt: string }[];
};
export type Feedback = {
  correct: boolean;
  expected: string;
  explanation: string;
};
export type Correction = Feedback & { finished: boolean };
export type Grade = Result & {
  feedback: (Feedback & { questionId: number })[];
};
export const percent = (r: Result) =>
  new Intl.NumberFormat("es-HN", { maximumFractionDigits: 1 }).format(
    (100 * r.correct) / r.total,
  ) + " %";
