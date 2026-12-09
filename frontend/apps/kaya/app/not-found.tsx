import Link from "next/link";
import { useTranslations } from "next-intl";

import { Button } from "@oba/ui/sky/button";
import { PageHeading } from "@oba/ui/sky/page-heading";

export default function NotFound() {
  const t = useTranslations("notFound");
  return (
    <div className="flex flex-col items-start gap-4">
      <PageHeading title={t("title")} description={t("description")} />
      <Button asChild>
        <Link href="/">{t("back")}</Link>
      </Button>
    </div>
  );
}
