import { useRouter } from 'expo-router';
import { useEffect, useState } from 'react';
import { ScrollView, Text, TextInput, View } from 'react-native';
import { Button } from '../lib/Button';
import { defaultServerUrl, getServerUrl, saveServerUrl } from '../lib/serverUrl';
import { colors, shared } from '../lib/theme';

export default function Settings() {
  const router = useRouter();
  const [url, setUrl] = useState('');
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    getServerUrl().then(setUrl);
  }, []);

  async function save() {
    if (await saveServerUrl(url)) {
      router.back();
    } else {
      setError('Enter an address such as http://192.168.0.10');
    }
  }

  return (
    <ScrollView style={shared.screen} contentContainerStyle={shared.content} keyboardShouldPersistTaps="handled">
      <View style={shared.card}>
        <Text style={shared.label}>Server address</Text>
        <TextInput
          style={shared.input}
          value={url}
          onChangeText={setUrl}
          accessibilityLabel="Server address"
          placeholder={defaultServerUrl()}
          placeholderTextColor={colors.muted}
          autoCapitalize="none"
          autoCorrect={false}
          keyboardType="url"
        />
        <Text style={shared.muted}>
          IP address of the computer that runs Docker. The phone must be in the same Wi-Fi. Leave the field empty to
          use the default ({defaultServerUrl()}).
        </Text>
        {error && <Text style={shared.error} accessibilityRole="alert">{error}</Text>}
      </View>
      <Button label="Save" onPress={save} />
    </ScrollView>
  );
}
