import {createRoot} from 'react-dom/client';
import {api} from './api';
import {App} from './App';
import {PhonePhoto} from './screens/PhonePhoto';
import {speak} from './texts';
import './styles.css';

const photoToken = new URLSearchParams(location.search).get('foto');
const root = createRoot(document.getElementById('root')!);
if (photoToken) {
  // The phone may speak another language than the home, but the home decides.
  void api.family().then(({language}) => speak(language), () => undefined).then(() => root.render(<PhonePhoto token={photoToken} />));
} else root.render(<App />);
