import type { Messages } from "next-intl";

import sharedMessages from "@oba/shared/locales/en";

import appMessages from "@/locales/en.json";

/**
 * Skills is English only. The shared top bar (app switcher, account
 * menu with the organizations) takes its words from the shared messages and Skills'
 * own pages from `locales/en.json`, so both are given without locale routing,
 * Skills' on top as in the other apps. The client provider, the server request
 * config and the helpers that build text outside React all read this one
 * object, so a word reads the same wherever it is rendered.
 */
export const LOCALE = "en";
export const messages: Messages = { ...sharedMessages, ...appMessages };
