import * as DocumentPicker from 'expo-document-picker';
import { useRouter } from 'expo-router';
import { useState } from 'react';
import { ScrollView, Text, TextInput, View } from 'react-native';
import { Button } from '../lib/Button';
import { toMessage, uploadDocument } from '../lib/api';
import { colors, shared } from '../lib/theme';

const MAX_FILE_SIZE = 20 * 1024 * 1024;

export default function Upload() {
  const router = useRouter();
  const [pdf, setPdf] = useState<DocumentPicker.DocumentPickerAsset | null>(null);
  const [title, setTitle] = useState('');
  const [description, setDescription] = useState('');
  const [error, setError] = useState<string | null>(null);
  const [uploading, setUploading] = useState(false);

  async function pick() {
    const result = await DocumentPicker.getDocumentAsync({ type: 'application/pdf' });
    if (result.canceled) return;
    const asset = result.assets[0];
    if (asset.size && asset.size > MAX_FILE_SIZE) {
      setError('The file is too large (maximum 20 MB).');
      return;
    }
    setError(null);
    setPdf(asset);
    if (!title.trim()) {
      setTitle(asset.name.replace(/\.pdf$/i, ''));
    }
  }

  async function upload() {
    if (!pdf || !title.trim()) {
      setError(pdf ? 'Title is required.' : 'Choose a PDF first.');
      return;
    }
    setError(null);
    setUploading(true);
    try {
      const created = await uploadDocument(title.trim(), description, pdf);
      router.replace({ pathname: '/documents/[id]', params: { id: created.id } });
    } catch (cause) {
      setError(toMessage(cause));
      setUploading(false);
    }
  }

  return (
    <ScrollView style={shared.screen} contentContainerStyle={shared.content} keyboardShouldPersistTaps="handled">
      <View style={shared.card}>
        <Text style={shared.label}>PDF</Text>
        <Text style={shared.muted}>{pdf ? pdf.name : 'No file selected'}</Text>
        <Button label={pdf ? 'Choose another PDF' : 'Choose PDF'} variant="outline" onPress={pick} />
      </View>
      <View style={shared.card}>
        <Text style={shared.label}>Title</Text>
        <TextInput
          style={shared.input}
          value={title}
          onChangeText={setTitle}
          accessibilityLabel="Title"
          placeholder="Enter document title"
          placeholderTextColor={colors.muted}
          maxLength={255}
        />
        <Text style={shared.label}>Description</Text>
        <TextInput
          style={[shared.input, { minHeight: 96, textAlignVertical: 'top' }]}
          value={description}
          onChangeText={setDescription}
          accessibilityLabel="Description"
          placeholder="Optional description"
          placeholderTextColor={colors.muted}
          maxLength={2000}
          multiline
        />
      </View>
      {error && <Text style={shared.error} accessibilityRole="alert">{error}</Text>}
      <Button label="Upload" onPress={upload} busy={uploading} />
    </ScrollView>
  );
}
