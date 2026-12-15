import { bootstrapApplication } from '@angular/platform-browser';
import { appConfig } from './app/app.config';
import { App } from './app/app';
import { demarrerMocks } from './mocks/demarrer';

demarrerMocks()
  .then(() => bootstrapApplication(App, appConfig))
  .catch((err) => console.error(err));
