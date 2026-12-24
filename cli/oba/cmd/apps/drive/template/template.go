// Package template builds oba drive template: list, create, download and upload the document
// templates of the organization.
package template

import "github.com/spf13/cobra"

const documentTemplateHelp = `A document template is reusable content of the organization: an .html file with the PDF
rendered from it, of type PROPOSAL, NDA, TERMS, CONTRACT, REPORT, SERVICE_SHEET, PRESENTATION or
OTHER, from which documents start ('oba drive create --template'). A template bound to a
legal entity serves that legal entity only; one without serves every legal entity. Documents
made from a template keep their own copy when the template changes. A mail is no document
template: use 'oba otak mail-template'.

A SIGNATURE template is the HTML signature of a mail ('oba otak outreach create --signature'):
an .html file with a <table id="signature">, uploaded without a PDF. The API keeps only that
table and refuses scripts, forms, style blocks and outside pictures (DOC_VAL_005); pictures go
in as data URIs, and local <img> files are inlined before the upload.

Reading needs the MEMBER role; create and upload need ADMIN. Details other than the content
(name, type, language, legal entity) are edited in the Otak web app.`

// NewCmd builds oba drive template with its list, create, download and upload
// subcommands.
func NewCmd() *cobra.Command {
	cmd := &cobra.Command{
		Use:   "template",
		Short: "List, create, download and upload the document templates of the organization",
		Long:  documentTemplateHelp,
	}
	cmd.AddCommand(newListCmd(), newCreateCmd(), newDownloadCmd(),
		newUploadCmd())
	return cmd
}
