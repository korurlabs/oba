import { AppMarkSvg, MARK_BODY, type AppMarkProps } from "./app-mark";

/** The Admin mark: a gear, for the people, devices and access set up in the app. */
export function UlakMark(props: AppMarkProps) {
  return (
    <AppMarkSvg {...props}>
      <path
        {...MARK_BODY}
        d="M10.37 4.99L10.57 2.51L13.43 2.51L13.63 4.99L15.81 5.89L17.70 4.28L19.72 6.30L18.11 8.19L19.01 10.37L21.49 10.57L21.49 13.43L19.01 13.63L18.11 15.81L19.72 17.70L17.70 19.72L15.81 18.11L13.63 19.01L13.43 21.49L10.57 21.49L10.37 19.01L8.19 18.11L6.30 19.72L4.28 17.70L5.89 15.81L4.99 13.63L2.51 13.43L2.51 10.57L4.99 10.37L5.89 8.19L4.28 6.30L6.30 4.28L8.19 5.89Z"
      />
      <path d="M12 15A3 3 0 1 0 12 9A3 3 0 1 0 12 15Z" />
    </AppMarkSvg>
  );
}
