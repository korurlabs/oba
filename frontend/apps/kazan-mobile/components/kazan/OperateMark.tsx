import Svg, { G, Path } from "react-native-svg";

import { useThemeColors } from "@/components/ui/use-theme-colors";

type OperateMarkProps = {
  /** Width and height in points; the drawing is square. */
  size: number;
};

/**
 * The Operate icon, a clipboard with two ticked lines, as the web apps show it
 * beside the app name. It carries no label of its own: it always stands next
 * to the name, so a screen reader reads the name once.
 */
export function OperateMark({ size }: OperateMarkProps) {
  const colors = useThemeColors();
  return (
    <Svg width={size} height={size} viewBox="0 0 24 24" fill="none" accessible={false}>
      <G stroke={colors.primary} strokeWidth={1.5} strokeLinecap="round" strokeLinejoin="round">
        <Path
          fill={colors.primary}
          fillOpacity={0.14}
          d="M7 4.5H17A2 2 0 0 1 19 6.5V19A2 2 0 0 1 17 21H7A2 2 0 0 1 5 19V6.5A2 2 0 0 1 7 4.5Z"
        />
        <Path d="M9 3H15V6H9ZM8 11L9.2 12.2L11.2 10M13.5 11.2H16M8 16L9.2 17.2L11.2 15M13.5 16.2H16" />
      </G>
    </Svg>
  );
}
