import cytoscape from 'cytoscape'
import type { GraphNode } from 'containers/tableGraph'
import { entityLabel } from 'containers/tableGraph'
import { entityRoom, handlesOf, measuredScale, MIN_NODE_SIZE, resizedBox, sizeNode, unsizeNode } from 'containers/tableGraphResize'

const START = { x: 100, y: 50, width: 80, height: 40 }

describe('resizedBox', () => {
    it('moves the right and the bottom edges with a corner, and keeps the left and the top ones in place', () => {
        const box = resizedBox(START, { x: 1, y: 1 }, 40, 10)

        expect(box).toEqual({ x: 120, y: 55, width: 120, height: 50 })
        expect(box.x - box.width / 2).toBe(START.x - START.width / 2)
        expect(box.y - box.height / 2).toBe(START.y - START.height / 2)
    })

    it('moves the left edge and keeps the right one in place', () => {
        const box = resizedBox(START, { x: -1, y: 0 }, -20, 99)

        expect(box).toEqual({ x: 90, y: 50, width: 100, height: 40 })
        expect(box.x + box.width / 2).toBe(START.x + START.width / 2)
    })

    it('moves the top edge alone from the middle of it', () => {
        expect(resizedBox(START, { x: 0, y: -1 }, 30, -10)).toEqual({ x: 100, y: 45, width: 80, height: 50 })
    })

    it('lets a box smaller than the least size grow, but neither shrink nor jump to the least size', () => {
        const small = { x: 0, y: 0, width: 200, height: 11 }

        expect(resizedBox(small, { x: 1, y: 1 }, 10, 0)).toEqual({ x: 5, y: 0, width: 210, height: 11 })
        expect(resizedBox(small, { x: 1, y: 1 }, 0, -5).height).toBe(11)
        expect(resizedBox(small, { x: 1, y: 1 }, 0, 9).height).toBe(20)
    })

    it('never makes a box smaller than the least size, and keeps the edge across in place', () => {
        const box = resizedBox(START, { x: 1, y: -1 }, -500, 500)

        expect(box.width).toBe(MIN_NODE_SIZE)
        expect(box.height).toBe(MIN_NODE_SIZE)
        expect(box.x - box.width / 2).toBe(START.x - START.width / 2)
        expect(box.y + box.height / 2).toBe(START.y + START.height / 2)
    })
})

describe('handlesOf', () => {
    it('resizes an entity box by its corners and edges, and a table block by its sides', () => {
        expect(handlesOf({ id: 'd', name: 'D', kind: 'Datatype' })).toHaveLength(8)
        expect(handlesOf({ id: 'r', name: 'R', kind: 'Rules' })).toEqual([{ x: -1, y: 0 }, { x: 1, y: 0 }])
    })
})

describe('entityRoom', () => {
    it('fits the characters of the widest monospaced font in a line, and the members under the name and the rule', () => {
        // a character is 6.2 px wide and a line 10 px high
        expect(entityRoom({ width: 620, height: 100 })).toEqual({ lineChars: 100, memberLines: 8 })
    })

    it('reads the text at the scale it was measured at, a size of a whole number of lines included', () => {
        const scale = { charWidth: 6, lineHeight: 37 / 3 }

        expect(entityRoom({ width: 300, height: 37, scale })).toEqual({ lineChars: 50, memberLines: 1 })
    })

    it('leaves a box too small for anything one member line and room for the ellipsis', () => {
        expect(entityRoom({ width: 1, height: 1 })).toEqual({ lineChars: 2, memberLines: 1 })
    })
})

const POLICY: GraphNode = {
    id: 'policy',
    name: 'Policy',
    kind: 'Datatype',
    fields: Array.from({ length: 20 }, (_, index) => ({ name: `field${index}`, type: 'String' })),
}

const TABLE: GraphNode = { id: 'rule', name: 'calculatePremiumForTheDriverOfTheVehicle', kind: 'Rules' }

const graphOf = (...nodes: GraphNode[]) => cytoscape({
    headless: true,
    styleEnabled: true,
    elements: nodes.map(node => ({ data: { id: node.id, label: node.name } })),
    style: [{ selector: 'node', style: { 'label': 'data(label)', 'width': 30, 'height': 10, 'text-wrap': 'ellipsis' } }],
})

describe('measuredScale', () => {
    it('reads the scale of the text off a box as wide as its longest line and as tall as its lines', () => {
        const cy = graphOf(POLICY)
        const element = cy.getElementById('policy')
        element.data('label', 'Policy\n──────\nfield0  String')
        element.style({ width: 84, height: 36 })

        expect(measuredScale(element)).toEqual({ charWidth: 6, lineHeight: 12 })
    })

    it('falls back on the widest monospaced font for a box drawn at no size', () => {
        const cy = graphOf(POLICY)
        const element = cy.getElementById('policy')
        element.style({ width: 0 })

        expect(measuredScale(element)).toEqual({ charWidth: 6.2, lineHeight: 10 })
    })
})

describe('sizeNode', () => {
    it('leaves the text of an entity box as it was when a handle is touched without a move', () => {
        const node: GraphNode = {
            id: 'quote',
            name: 'Quote',
            kind: 'Datatype',
            fields: [{ name: 'aFieldNameOfFiftyCharactersLongForTheBoxToCut', type: 'String' }, { name: 'b', type: 'Integer' }],
        }
        const cy = graphOf(node)
        const element = cy.getElementById('quote')
        const label = entityLabel(node)
        element.data('label', label)
        // drawn in a font of 6 px a character and 11.5 px a line, narrower and taller than the widest one
        const lines = label.split('\n')
        element.style({ width: 6 * Math.max(...lines.map(line => line.length)), height: 11.5 * lines.length })

        const scale = measuredScale(element)
        sizeNode(element, node, { width: element.width(), height: element.height(), scale })

        expect(element.data('label')).toBe(label)
    })

    it('lets the name of a table wrap within the width it is given, and leaves the height to the name', () => {
        const cy = graphOf(TABLE)
        const element = cy.getElementById('rule')

        sizeNode(element, TABLE, { width: 140, height: 60 })

        expect(element.width()).toBe(140)
        expect(element.height()).toBe(10)
        expect(element.style('text-max-width')).toBe('140px')
        expect(element.style('text-wrap')).toBe('wrap')
        expect(element.style('text-overflow-wrap')).toBe('anywhere')
        expect(element.data('label')).toBe(TABLE.name)
    })

    it('lists as much of a datatype as its entity box has room for', () => {
        const cy = graphOf(POLICY)
        const element = cy.getElementById('policy')

        // room for the name, the rule and 24 member lines: every field is listed
        sizeNode(element, POLICY, { width: 300, height: 260 })
        expect(element.data('label').split('\n')).toHaveLength(22)
        expect(element.style('text-overflow-wrap')).toBe('whitespace')

        // room for 5 member lines: four fields and the count of the rest
        sizeNode(element, POLICY, { width: 300, height: 70 })
        expect(element.data('label').split('\n').slice(2)).toEqual(['field0  String', 'field1  String', 'field2  String', 'field3  String', '… +16 more'])
    })

    it('gives a resized box its own size and its own label back', () => {
        const cy = graphOf(POLICY, TABLE)
        const entity = cy.getElementById('policy')
        const table = cy.getElementById('rule')
        sizeNode(entity, POLICY, { width: 300, height: 70 })
        sizeNode(table, TABLE, { width: 140, height: 60 })

        unsizeNode(entity, POLICY)
        unsizeNode(table, TABLE)

        expect(table.width()).toBe(30)
        expect(table.style('text-wrap')).toBe('ellipsis')
        expect(table.data('label')).toBe(TABLE.name)
        // the box of its own size lists twelve fields and counts the rest
        expect(entity.width()).toBe(30)
        expect(entity.data('label').split('\n').slice(-1)).toEqual(['… +8 more'])
    })
})
