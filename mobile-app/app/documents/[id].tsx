import { useFocusEffect, useLocalSearchParams, useRouter } from 'expo-router';
import { useCallback, useState } from 'react';
import { ActivityIndicator, Alert, Platform, ScrollView, Text, View } from 'react-native';
import { Button } from '../../lib/Button';
import { DmsDocument, deleteDocument, formatDate, getDocument, toMessage } from '../../lib/api';
import { colors, shared } from '../../lib/theme';

const SUMMARY_POLL_INTERVAL_MS = 3000;

export default function DocumentDetail() {
  const id = Number(useLocalSearchParams<{ id: string }>().id);
  const router = useRouter();
  const [document, setDocument] = useState<DmsDocument | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [deleting, setDeleting] = useState(false);

  // Loads the document and repeats this while the workers are still generating the summary
  useFocusEffect(
    useCallback(() => {
      let active = true;
      let timer: ReturnType<typeof setTimeout>;
      async function load() {
        let pending = true;
        try {
          const loaded = await getDocument(id);
          if (!active) return;
          setDocument(loaded);
          setError(null);
          pending = loaded.summaryStatus === 'PENDING';
        } catch (cause) {
          if (!active) return;
          setError(toMessage(cause));
        }
        if (pending) {
          timer = setTimeout(load, SUMMARY_POLL_INTERVAL_MS);
        }
      }
      load();
      return () => {
        active = false;
        clearTimeout(timer);
      };
    }, [id])
  );

  async function remove() {
    setDeleting(true);
    try {
      await deleteDocument(id);
      router.back();
    } catch (cause) {
      setError(toMessage(cause));
      setDeleting(false);
    }
  }

  function confirmDelete() {
    if (Platform.OS === 'web') {
      // Alert has no buttons in the browser
      if (window.confirm('Delete this document?')) remove();
      return;
    }
    Alert.alert('Delete this document?', 'This cannot be undone.', [
      { text: 'Cancel', style: 'cancel' },
      { text: 'Delete', style: 'destructive', onPress: remove },
    ]);
  }

  return (
    <ScrollView style={shared.screen} contentContainerStyle={shared.content}>
      {error && <Text style={shared.error} accessibilityRole="alert">{error}</Text>}
      {!document && !error && <ActivityIndicator size="large" color={colors.primary} />}
      {document && (
        <>
          <View style={shared.card}>
            <Text style={shared.title}>{document.title}</Text>
            <Text style={shared.muted}>Created: {formatDate(document.createdAt)}</Text>
            {document.collectionName && <Text style={shared.muted}>Collection: {document.collectionName}</Text>}
            <Text style={shared.body}>{document.description ?? 'No description provided'}</Text>
          </View>
          {document.summaryStatus && (
            <View style={shared.card} accessibilityLiveRegion="polite">
              <Text style={shared.label}>Summary</Text>
              {document.summaryStatus === 'COMPLETED' && (
                <Text style={shared.body} selectable>{document.summary}</Text>
              )}
              {document.summaryStatus === 'PENDING' && (
                <>
                  <Text style={shared.muted}>The summary is being generated …</Text>
                  <ActivityIndicator color={colors.primary} />
                </>
              )}
              {document.summaryStatus === 'FAILED' && (
                <Text style={shared.error}>The summary could not be generated.</Text>
              )}
            </View>
          )}
          <Button label="Delete" variant="danger" onPress={confirmDelete} busy={deleting} />
        </>
      )}
    </ScrollView>
  );
}
