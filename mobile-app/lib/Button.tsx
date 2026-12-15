import { ActivityIndicator, Pressable, StyleSheet, Text } from 'react-native';
import { colors } from './theme';

interface Props {
  label: string;
  onPress: () => void;
  variant?: 'primary' | 'outline' | 'danger';
  busy?: boolean;
}

export function Button({ label, onPress, variant = 'primary', busy = false }: Props) {
  const textColor = { primary: '#fff', outline: colors.primary, danger: colors.error }[variant];
  return (
    <Pressable
      accessibilityRole="button"
      accessibilityLabel={label}
      accessibilityState={{ busy, disabled: busy }}
      disabled={busy}
      onPress={onPress}
      style={({ pressed }) => [
        styles.button,
        variant === 'primary' ? styles.filled : { borderWidth: 1, borderColor: textColor },
        (pressed || busy) && styles.dimmed,
      ]}
    >
      {busy ? <ActivityIndicator color={textColor} /> : <Text style={[styles.text, { color: textColor }]}>{label}</Text>}
    </Pressable>
  );
}

const styles = StyleSheet.create({
  button: { minHeight: 48, borderRadius: 24, alignItems: 'center', justifyContent: 'center', paddingHorizontal: 20 },
  filled: { backgroundColor: colors.primary },
  dimmed: { opacity: 0.6 },
  text: { fontSize: 16, fontWeight: '600' },
});
