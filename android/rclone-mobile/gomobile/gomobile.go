package gomobile

import (
	"github.com/rclone/rclone/fs/config/configfile"
	"github.com/rclone/rclone/librclone/librclone"

	_ "github.com/rclone/rclone/backend/all"
	_ "github.com/rclone/rclone/lib/plugin"
	_ "golang.org/x/mobile/event/key"
)

func RcloneInitialize(configPath string) string {
	if err := configfile.SetConfigPath(configPath); err != nil {
		return err.Error()
	}
	librclone.Initialize()
	configfile.LoadedData()
	return ""
}

func RcloneFinalize() {
	librclone.Finalize()
}

type RcloneRPCResult struct {
	Output string
	Status int
}

func RcloneRPC(method string, input string) *RcloneRPCResult {
	output, status := librclone.RPC(method, input)
	return &RcloneRPCResult{Output: output, Status: status}
}
