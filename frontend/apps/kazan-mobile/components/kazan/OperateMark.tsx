import Svg, { Rect } from "react-native-svg";

import { useThemeColors } from "@/components/ui/use-theme-colors";

type OperateMarkProps = {
  /** Width and height in points; the drawing is square. */
  size: number;
};

/**
 * The Work mark, three columns of a board, as the web apps show it beside the
 * app name. The middle column sits in front in a deeper shade of the theme
 * colour, drawn as a black wash over it because React Native has no colour
 * mixing. It carries no label of its own: it always stands next to the name,
 * so a screen reader reads the name once.
 */
export function OperateMark({ size }: OperateMarkProps) {
  const colors = useThemeColors();
  return (
    <Svg width={size} height={size} viewBox="0 0 24 24" accessible={false}>
      <Rect x={2} y={3} width={7} height={18} rx={2} fill={colors.primary} />
      <Rect x={15} y={3} width={7} height={8.5} rx={2} fill={colors.primary} />
      <Rect x={8} y={3} width={8} height={13} rx={2} fill={colors.primary} />
      <Rect x={8} y={3} width={8} height={13} rx={2} fill="#000000" fillOpacity={0.32} />
    </Svg>
  );
}
