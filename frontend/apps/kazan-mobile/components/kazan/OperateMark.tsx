import Svg, { Path } from "react-native-svg";

import { useThemeColors } from "@/components/ui/use-theme-colors";

type OperateMarkProps = {
  /** Width and height in points; the drawing is square. */
  size: number;
};

/** The middle column, drawn twice: once in the theme colour, once as the shade over it. */
const MIDDLE_COLUMN = "M9.1 3H14.9V13.25L9.1 15.5Z";

/**
 * The Work mark, three columns of a board with slanted ends, as the web apps
 * show it beside the app name. The middle column sits in a deeper shade of the
 * theme colour, drawn as a black wash over it because React Native has no
 * colour mixing. It carries no label of its own: it always stands next to the
 * name, so a screen reader reads the name once.
 */
export function OperateMark({ size }: OperateMarkProps) {
  const colors = useThemeColors();
  return (
    <Svg width={size} height={size} viewBox="0 0 24 24" accessible={false}>
      <Path d="M3.5 3H7.8V19.25L2 21.5V4.5Z" fill={colors.primary} />
      <Path d={MIDDLE_COLUMN} fill={colors.primary} />
      <Path d={MIDDLE_COLUMN} fill="#000000" fillOpacity={0.32} />
      <Path d="M16.2 3H22V9.25L16.2 11.5Z" fill={colors.primary} />
    </Svg>
  );
}
