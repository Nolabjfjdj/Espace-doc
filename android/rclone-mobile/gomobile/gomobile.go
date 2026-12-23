package gomobile

import (
	"context"
	"errors"
	"io"

	"github.com/rclone/rclone/fs"
	"github.com/rclone/rclone/fs/config"
	"github.com/rclone/rclone/librclone/librclone"

	_ "github.com/rclone/rclone/backend/all"
	_ "github.com/rclone/rclone/lib/plugin"
	_ "golang.org/x/mobile/event/key"
)

func RcloneInitialize(configPath string) string {
	if err := config.SetConfigPath(configPath); err != nil {
		return err.Error()
	}
	librclone.Initialize()
	config.LoadedData()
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

func RcloneReadACLManifest(remote string) *RcloneRPCResult {
	ctx := context.Background()
	f, err := fs.NewFs(ctx, remote)
	if err != nil {
		return &RcloneRPCResult{Output: err.Error(), Status: 500}
	}
	o, err := f.NewObject(ctx, ".rclone-winacl.json")
	if errors.Is(err, fs.ErrorObjectNotFound) {
		return &RcloneRPCResult{Output: "ACL manifest not found", Status: 404}
	}
	if err != nil {
		return &RcloneRPCResult{Output: err.Error(), Status: 500}
	}
	rc, err := o.Open(ctx)
	if err != nil {
		return &RcloneRPCResult{Output: err.Error(), Status: 500}
	}
	defer rc.Close()
	data, err := io.ReadAll(io.LimitReader(rc, 64<<20))
	if err != nil {
		return &RcloneRPCResult{Output: err.Error(), Status: 500}
	}
	return &RcloneRPCResult{Output: string(data), Status: 200}
}
