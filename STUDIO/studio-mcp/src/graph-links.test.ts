/**
 * Tests of src/graph-links.ts: the addresses that open a dependency graph of OpenL Studio.
 */

import { describe, it, expect } from 'vitest'
import { OpenLClient } from './client.js'
import { moduleGraphLink } from './graph-links.js'

const client = new OpenLClient({ baseUrl: 'https://studio.example.com/openl', publicUrl: 'https://rules.example.com/openl/' })

describe('moduleGraphLink', () => {
    it('opens the graph of the modules, at the module named', () => {
        expect(moduleGraphLink(client, { projectId: 'P1' })).toBe('https://rules.example.com/openl/projects/P1/graph')
        expect(moduleGraphLink(client, { projectId: 'P1', module: 'Auto Rates/Zone & Area' }))
            .toBe('https://rules.example.com/openl/projects/P1/graph?module=Auto+Rates%2FZone+%26+Area')
    })

    it('opens the graph of the projects alone, of a project downloaded from the Maven repository too', () => {
        expect(moduleGraphLink(client, { projectId: 'maven:com.example:domain:1.0.0', level: 'projects' }))
            .toBe('https://rules.example.com/openl/projects/maven%3Acom.example%3Adomain%3A1.0.0/graph?level=projects')
    })
})
