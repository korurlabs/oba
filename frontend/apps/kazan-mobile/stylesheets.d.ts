/*
 * Stylesheets imported for their side effect: global.css, which NativeWind
 * compiles into the app's styles, and the editor stylesheets of the DOM
 * description editor. Metro bundles them; TypeScript only has to know that
 * the import resolves, since a stylesheet exports nothing.
 */
declare module "*.css";
