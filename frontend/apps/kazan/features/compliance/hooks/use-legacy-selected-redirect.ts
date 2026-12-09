"use client";

import { useEffect } from "react";
import { useTranslations } from "next-intl";
import { useQueryState } from "nuqs";
import { toast } from "sonner";
import { useRouter } from "@oba/shared/libs/i18n/navigation";
import { assetHref, policyHref, riskHref } from "../lib/compliance-routes";
import { assetErrorKey, policyErrorKey, riskErrorKey } from "../lib/register-errors";
import { parseAsId } from "./register-filter-params";
import { useAssetDetail } from "./use-assets";
import { usePolicyDetail } from "./use-policies";
import { useRiskDetail } from "./use-risks";

/**
 * An item's panel once opened on its register with `?selected=<id>`. Links
 * shared or bookmarked in that form still lead to the item, now on its own
 * page.
 */
function useSelectedParam() {
  return useQueryState("selected", parseAsId);
}

/**
 * Sends an old link to an asset's panel, `/compliance/assets?selected=<id>`,
 * to the asset's page. The asset is read by id for its key; one without a
 * key keeps its id in the address. An asset that is gone, or a read that
 * failed, says so and leaves the reader on the register.
 */
export function useLegacyAssetRedirect() {
  const t = useTranslations("compliance");
  const router = useRouter();
  const [selected, setSelected] = useSelectedParam();
  const query = useAssetDetail(selected);
  const asset = query.data?.data;
  const error = query.error;

  useEffect(() => {
    if (asset) router.replace(assetHref(asset.key ?? asset.id));
  }, [asset, router]);

  useEffect(() => {
    if (!error) return;
    toast.error(
      assetErrorKey(error) === "notFound"
        ? t("assets.errors.notFound")
        : t("register.detailLoadError")
    );
    void setSelected(null);
  }, [error, t, setSelected]);
}

/**
 * Sends an old link to a risk's panel, `/compliance/risks?selected=<id>`, to
 * the risk's page, read by id for its key. A risk that is gone, or a read
 * that failed, says so and leaves the reader on the register.
 */
export function useLegacyRiskRedirect() {
  const t = useTranslations("compliance");
  const router = useRouter();
  const [selected, setSelected] = useSelectedParam();
  const query = useRiskDetail(selected);
  const risk = query.data?.data;
  const error = query.error;

  useEffect(() => {
    if (risk) router.replace(riskHref(risk.key));
  }, [risk, router]);

  useEffect(() => {
    if (!error) return;
    toast.error(
      riskErrorKey(error) === "notFound"
        ? t("risks.errors.notFound")
        : t("register.detailLoadError")
    );
    void setSelected(null);
  }, [error, t, setSelected]);
}

/**
 * Sends an old link to a policy's panel, `/compliance/policies?selected=<id>`,
 * to the policy's page, read by id for its key. A policy that is gone, or a
 * read that failed, says so and leaves the reader on the register.
 */
export function useLegacyPolicyRedirect() {
  const t = useTranslations("compliance");
  const router = useRouter();
  const [selected, setSelected] = useSelectedParam();
  const query = usePolicyDetail(selected);
  const policy = query.data?.data;
  const error = query.error;

  useEffect(() => {
    if (policy) router.replace(policyHref(policy.key));
  }, [policy, router]);

  useEffect(() => {
    if (!error) return;
    toast.error(
      policyErrorKey(error) === "notFound"
        ? t("policies.errors.notFound")
        : t("register.detailLoadError")
    );
    void setSelected(null);
  }, [error, t, setSelected]);
}
