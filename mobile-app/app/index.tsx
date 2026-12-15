import { MaterialIcons } from '@expo/vector-icons';
import { Stack, useFocusEffect, useRouter } from 'expo-router';
import { useCallback, useRef, useState } from 'react';
import { ActivityIndicator, FlatList, Pressable, RefreshControl, StyleSheet, Text, TextInput, View } from 'react-native';
import { useSafeAreaInsets } from 'react-native-safe-area-context';
import { DmsDocument, formatDate, listDocuments, searchDocuments, toMessage } from '../lib/api';
import { colors, shared } from '../lib/theme';

const SEARCH_DELAY_MS = 300;

export default function DocumentList() {
  const router = useRouter();
  const insets = useSafeAreaInsets();
  const [documents, setDocuments] = useState<DmsDocument[] | null>(null);
  const [query, setQuery] = useState('');
  const [error, setError] = useState<string | null>(null);
  const [refreshing, setRefreshing] = useState(false);
  const latestRequest = useRef(0);

  const load = useCallback(async (term: string) => {
    const request = ++latestRequest.current;
    try {
      const result = term ? await searchDocuments(term) : await listDocuments();
      if (request === latestRequest.current) {
        setDocuments(result);
        setError(null);
      }
    } catch (cause) {
      if (request === latestRequest.current) {
        setDocuments([]);
        setError(toMessage(cause));
      }
    }
  }, []);

  // Runs when the screen is shown again (e.g. after an upload) and shortly after the last key press
  useFocusEffect(
    useCallback(() => {
      const term = query.trim();
      const timer = setTimeout(() => load(term), term ? SEARCH_DELAY_MS : 0);
      return () => clearTimeout(timer);
    }, [load, query])
  );

  async function refresh() {
    setRefreshing(true);
    await load(query.trim());
    setRefreshing(false);
  }

  return (
    <View style={shared.screen}>
      <Stack.Screen
        options={{
          headerRight: () => (
            <Pressable
              accessibilityRole="button"
              accessibilityLabel="Settings"
              hitSlop={12}
              onPress={() => router.push('/settings')}
            >
              <MaterialIcons name="settings" size={24} color="#fff" style={styles.headerIcon} />
            </Pressable>
          ),
        }}
      />
      <View style={styles.search}>
        <TextInput
          style={shared.input}
          value={query}
          onChangeText={setQuery}
          placeholder="Search title, description and content"
          placeholderTextColor={colors.muted}
          accessibilityLabel="Search documents"
          autoCapitalize="none"
          autoCorrect={false}
          clearButtonMode="while-editing"
          maxLength={200}
          returnKeyType="search"
        />
      </View>
      {documents === null ? (
        <ActivityIndicator style={styles.loading} size="large" color={colors.primary} />
      ) : (
        <FlatList
          data={documents}
          keyExtractor={(document) => String(document.id)}
          contentContainerStyle={[styles.list, { paddingBottom: insets.bottom + 96 }]}
          keyboardShouldPersistTaps="handled"
          refreshControl={<RefreshControl refreshing={refreshing} onRefresh={refresh} />}
          ListEmptyComponent={
            <Text style={[error ? shared.error : shared.muted, styles.empty]}>{error ?? 'No documents found.'}</Text>
          }
          renderItem={({ item }) => (
            <Pressable
              accessibilityRole="button"
              onPress={() => router.push({ pathname: '/documents/[id]', params: { id: item.id } })}
              style={({ pressed }) => [shared.card, pressed && styles.pressed]}
            >
              <Text style={shared.label} numberOfLines={2}>{item.title}</Text>
              <Text style={shared.muted}>
                {formatDate(item.createdAt)}{item.collectionName ? ` · ${item.collectionName}` : ''}
              </Text>
              {item.summaryStatus === 'COMPLETED' && (
                <Text style={shared.muted} numberOfLines={2}>{item.summary}</Text>
              )}
            </Pressable>
          )}
        />
      )}
      <Pressable
        accessibilityRole="button"
        accessibilityLabel="Upload PDF"
        onPress={() => router.push('/upload')}
        style={({ pressed }) => [styles.fab, { bottom: insets.bottom + 20 }, pressed && styles.pressed]}
      >
        <MaterialIcons name="add" size={28} color="#fff" />
      </Pressable>
    </View>
  );
}

const styles = StyleSheet.create({
  headerIcon: { marginHorizontal: 8 },
  search: { padding: 16, paddingBottom: 8 },
  loading: { marginTop: 48 },
  list: { paddingHorizontal: 16, paddingTop: 8, gap: 12 },
  empty: { textAlign: 'center', marginTop: 48 },
  pressed: { opacity: 0.7 },
  fab: {
    position: 'absolute',
    right: 20,
    width: 60,
    height: 60,
    borderRadius: 30,
    backgroundColor: colors.primary,
    alignItems: 'center',
    justifyContent: 'center',
    elevation: 4,
  },
});
