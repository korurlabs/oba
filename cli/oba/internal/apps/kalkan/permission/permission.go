// Package permission reads and changes who holds which level on a Kalkan root page. Levels sit on
// roots only and reach the whole subtree: VIEW reads, EDIT also writes pages, MANAGE also changes
// the grants. An organization OWNER holds MANAGE on every root without a grant, and whoever
// creates a root is granted MANAGE on it. The API replaces the complete list of grants in one
// call, so a grant or a revoke reads the list, changes one entry and sends the list back.
package permission
