import type { Metadata } from "next";
import { getTranslations } from "next-intl/server";

import { LessonDetail } from "@/features/lessons/components";

export async function generateMetadata(): Promise<Metadata> {
  const t = await getTranslations("pages.titles");
  return { title: t("lesson") };
}

/** One lesson with its text, repository, author and session. */
export default async function LessonRoute({ params }: { params: Promise<{ lessonId: string }> }) {
  const { lessonId } = await params;
  return <LessonDetail lessonId={lessonId} />;
}
