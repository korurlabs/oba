import { DRIVE_MARK_BOX, DriveMark } from "@oba/shared/components/app-marks/drive-mark";

export type DriveLogoProps = {
  className?: string;
};

/** The Korur blue of the Otak wordmark, so the apps read as one family. */
const LOGO_BLUE = "#2f8fe9";

/**
 * The Drive wordmark, the shared folder mark beside the name, shown at the
 * start of the top bar. It follows the Otak wordmark: the same height, the
 * same blue and a semibold serif name.
 */
export function DriveLogo({ className = "h-5 w-auto" }: DriveLogoProps) {
  return (
    <svg
      xmlns="http://www.w3.org/2000/svg"
      viewBox="0 0 470 164"
      width={470}
      height={164}
      role="img"
      aria-label="Drive"
      className={className}
    >
      <DriveMark {...DRIVE_MARK_BOX} />
      <text
        x={214}
        y={135}
        fill={LOGO_BLUE}
        fontFamily="Georgia, 'Times New Roman', serif"
        fontSize={128}
        fontWeight={600}
      >
        Drive
      </text>
    </svg>
  );
}
